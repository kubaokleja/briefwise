"""D1 revisit (Domain Questions Log 2026-10-23): do headline embeddings separate same-event news better than trigrams?

Reads the git-ignored labelling CSV, takes every labelled duplicate pair (duplicate_of_id) and every distinct pair the
dedup rule would compare (a shared ticker, published within 48 h, not in the same duplicate group), embeds the
headlines with a local Ollama model and prints the cosine similarity distribution of both groups next to pg_trgm-style
trigram similarity, plus precision / recall per threshold. Prints aggregates and pair scores only to the console:
the headlines are Finnhub data (personal use), so nothing here is written to the repo.

Usage (repo root, Ollama running with the model pulled):
    python evals/labelling/d1_embedding_similarity.py evals/labelling/headlines_to_label.csv
"""
import csv
import itertools
import json
import math
import re
import statistics
import sys
import urllib.request
from datetime import datetime, timedelta

OLLAMA = "http://localhost:11434/api/embed"
MODEL = "nomic-embed-text:v1.5"
PREFIXES = {"clustering": "clustering: ", "search_document": "search_document: "}
WINDOW = timedelta(hours=48)


def parse_time(text):
    return datetime.strptime(text.strip()[:19], "%Y-%m-%d %H:%M:%S")


def tickers(row):
    return {t for t in re.split(r"[;,\s]+", row["tickers"]) if t}


def trigrams(text):
    """pg_trgm: lower case, words of letters/digits, each padded with two spaces before and one after."""
    grams = set()
    for word in re.findall(r"[0-9a-z]+", text.lower()):
        padded = "  " + word + " "
        grams.update(padded[i:i + 3] for i in range(len(padded) - 2))
    return grams


def trigram_similarity(a, b):
    ta, tb = trigrams(a), trigrams(b)
    return len(ta & tb) / len(ta | tb) if ta and tb else 0.0


def embed(texts):
    vectors = []
    for start in range(0, len(texts), 32):
        body = json.dumps({"model": MODEL, "input": texts[start:start + 32], "truncate": False}).encode()
        request = urllib.request.Request(OLLAMA, body, {"Content-Type": "application/json"})
        with urllib.request.urlopen(request, timeout=300) as response:
            vectors.extend(json.load(response)["embeddings"])
    return vectors


def cosine(a, b):
    dot = sum(x * y for x, y in zip(a, b))
    return dot / (math.sqrt(sum(x * x for x in a)) * math.sqrt(sum(y * y for y in b)))


def groups(rows):
    """Union-find over duplicate_of_id, so A~B and B~C put A and C in one group."""
    parent = {r["id"]: r["id"] for r in rows}

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    for r in rows:
        target = r["duplicate_of_id"].strip()
        if target and target in parent:
            parent[find(r["id"])] = find(target)
    return find


def summary(values):
    values = sorted(values)
    q = statistics.quantiles(values, n=4) if len(values) >= 4 else [values[0], statistics.median(values), values[-1]]
    return f"n={len(values):4d} min={values[0]:.3f} p25={q[0]:.3f} median={q[1]:.3f} p75={q[2]:.3f} max={values[-1]:.3f}"


def thresholds(dup, distinct, steps):
    for t in steps:
        tp = sum(1 for v in dup if v >= t)
        fp = sum(1 for v in distinct if v >= t)
        precision = tp / (tp + fp) if tp + fp else float("nan")
        print(f"    >= {t:.2f}: recall {tp}/{len(dup)} = {tp / len(dup):.2f}, false positives {fp}, "
              f"precision {precision:.2f}")


def main(path):
    rows = list(csv.DictReader(open(path, encoding="utf-8")))
    by_id = {r["id"]: r for r in rows}
    find = groups(rows)
    dup_pairs = [(r, by_id[r["duplicate_of_id"].strip()]) for r in rows
                 if r["duplicate_of_id"].strip() in by_id]
    distinct_pairs = [(a, b) for a, b in itertools.combinations(rows, 2)
                      if tickers(a) & tickers(b) and find(a["id"]) != find(b["id"])
                      and abs(parent_time(a) - parent_time(b)) <= WINDOW]
    print(f"{len(rows)} rows, {len(dup_pairs)} labelled duplicate pairs, {len(distinct_pairs)} distinct pairs "
          f"(shared ticker, within 48 h)")

    ids = sorted({r["id"] for pair in dup_pairs + distinct_pairs for r in pair})
    print("\ntrigram (pg_trgm-style, headline):")
    dup_tri = [trigram_similarity(a["headline"], b["headline"]) for a, b in dup_pairs]
    distinct_tri = [trigram_similarity(a["headline"], b["headline"]) for a, b in distinct_pairs]
    print("  duplicates", summary(dup_tri))
    print("  distinct  ", summary(distinct_tri))
    thresholds(dup_tri, distinct_tri, [0.3, 0.4, 0.5, 0.6])

    for name, prefix in PREFIXES.items():
        vectors = dict(zip(ids, embed([prefix + by_id[i]["headline"] for i in ids])))
        dup = [cosine(vectors[a["id"]], vectors[b["id"]]) for a, b in dup_pairs]
        distinct = [cosine(vectors[a["id"]], vectors[b["id"]]) for a, b in distinct_pairs]
        print(f"\n{MODEL} '{prefix.strip()}' (headline):")
        print("  duplicates", summary(dup))
        print("  distinct  ", summary(distinct))
        thresholds(dup, distinct, [0.70, 0.75, 0.80, 0.85, 0.90])
        print("  duplicate pairs, lowest first (cosine / trigram):")
        for (a, b), c, t in sorted(zip(dup_pairs, dup, dup_tri), key=lambda x: x[1])[:10]:
            print(f"    {c:.3f} / {t:.2f}  {a['headline'][:60]!r} ~ {b['headline'][:60]!r}")
        print("  distinct pairs, highest first:")
        for (a, b), c in sorted(zip(distinct_pairs, distinct), key=lambda x: -x[1])[:8]:
            print(f"    {c:.3f}  {a['headline'][:60]!r} ~ {b['headline'][:60]!r}")


def parent_time(row):
    return parse_time(row["published_at"])


if __name__ == "__main__":
    main(sys.argv[1])
