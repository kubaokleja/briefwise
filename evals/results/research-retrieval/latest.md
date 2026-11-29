## RAG retrieval eval

**PASSED**: filtered recall@5 0.5789 vs baseline 0.5789 (+0.0000)

Model `nomic-embed-text:v1.5`, chunker `chunks-1/512-64-100`, query vectors `replay`, golden set 45 cases (`88370b474d07`), ran 2026-11-29T17:07:20.657313400Z.

Search method `VECTOR` (gated).

| Mode | Cases | recall@5 | hit@5 | MRR@10 | nDCG@10 | ANN recall@5 |
|---|---|---|---|---|---|---|
| UNFILTERED | 38 | 0.579 | 0.605 | 0.392 | 0.431 | 0.996 |
| FILTERED (gated) | 38 | 0.579 | 0.605 | 0.395 | 0.438 | 0.996 |

All search methods (ADR 0036):

| Method | Mode | recall@5 | hit@5 | MRR@10 | nDCG@10 | ANN recall@5 |
|---|---|---|---|---|---|---|
| VECTOR (gated) | UNFILTERED | 0.579 | 0.605 | 0.392 | 0.431 | 0.996 |
| VECTOR (gated) | FILTERED | 0.579 | 0.605 | 0.395 | 0.438 | 0.996 |
| KEYWORD | UNFILTERED | 0.079 | 0.079 | 0.066 | 0.069 | 1.000 |
| KEYWORD | FILTERED | 0.184 | 0.184 | 0.124 | 0.167 | 1.000 |
| HYBRID | UNFILTERED | 0.276 | 0.289 | 0.182 | 0.252 | 1.000 |
| HYBRID | FILTERED | 0.303 | 0.316 | 0.219 | 0.286 | 1.000 |

Top-1 similarity (input for the slice 7 "I don't know" decision):

| Mode | answerable mean | answerable min | unanswerable mean | unanswerable max |
|---|---|---|---|---|
| UNFILTERED | 0.742 | 0.684 | 0.711 | 0.781 |
| FILTERED | 0.742 | 0.684 | 0.711 | 0.781 |

### Misses (filtered): 17

- `aapl-01` recall@5 0.00: What pushed Apple's product margins up this fiscal year?
  - 0000320193-26-000024 EX-99.1 #0 (0.769)
  - 0000320193-26-000011 EX-99.1 #0 (0.756)
  - 0000320193-26-000018 EX-99.1 #0 (0.749)
- `aapl-03` recall@5 0.00: Did Apple raise new debt in November?
  - 0000320193-26-000011 EX-99.1 #0 (0.712)
  - 0000320193-26-000024 EX-99.1 #0 (0.710)
  - 0000320193-26-000018 EX-99.1 #0 (0.706)
- `amzn-01` recall@5 0.00: How much did Amazon invest in data-centre and warehouse capacity in the first quarter?
  - 0001018724-26-000012 EX-99.1 #0 (0.738)
  - 0001018724-26-000002 EX-99.1 #2 (0.735)
  - 0001104659-26-041034 EX-99.1 #21 (0.734)
- `amzn-03` recall@5 0.00: How fast did Amazon's cloud unit grow at the start of the year?
  - 0001018724-26-000002 EX-99.1 #2 (0.753)
  - 0001018724-26-000012 EX-99.1 #1 (0.723)
  - 0001104659-26-041034 EX-99.1 #7 (0.722)
- `nvda-04` recall@5 0.00: Is Nvidia still selling its older data-centre GPUs into China?
  - 0001045810-26-000052 I-2 #2 (0.750)
  - 0001045810-26-000052 II-1A #15 (0.744)
  - 0001045810-26-000075 II-1A #10 (0.741)
- `jpm-02` recall@5 0.00: What economic worries did JPMorgan's CEO flag with the Q3 numbers?
  - 0001628280-26-008131 1A #11 (0.728)
  - 0001628280-26-008131 1A #13 (0.716)
  - 0001628280-26-008131 1A #14 (0.712)
- `jpm-03` recall@5 0.00: Why did JPMorgan buy back less stock last quarter?
  - 0001628280-26-008131 1A #23 (0.738)
  - 0001628280-26-008131 1A #22 (0.719)
  - 0001628280-26-008131 1A #15 (0.717)
- `ko-03` recall@5 0.00: Has Coca-Cola handed its Indian bottlers over to partners?
  - 0001628280-26-006642 EX-99.1 #52 (0.723)
  - 0001628280-26-049922 EX-99.1 #46 (0.722)
  - 0001628280-26-010047 1A #18 (0.721)
- `pg-01` recall@5 0.00: What was P&G's like-for-like revenue growth last quarter?
  - 0000080424-26-000250 EX-99.1 #4 (0.760)
  - 0000080424-26-000093 EX-99.1 #0 (0.759)
  - 0000080424-26-000093 EX-99.1 #5 (0.755)
- `pg-02` recall@5 0.00: Why did P&G take a charge on its razor brand?
  - 0000080424-26-000094 EX-99.1 #1 (0.684)
  - 0000080424-26-000002 EX-99.1 #0 (0.681)
  - 0000080424-26-000006 EX-99.1 #8 (0.681)
- `xom-02` recall@5 0.00: Is Exxon paying off any subsidiary bonds ahead of maturity?
  - 0002115436-26-000018 EX-99.1 #4 (0.717)
  - 0002115436-26-000006 EX-99.1 #4 (0.716)
  - 0001193125-26-402986 8.01 #0 (0.715)
- `multi-01` recall@5 0.00: Compare the recent bond deals of Apple and Nvidia.
  - 0001045810-26-000069 EX-99.1 #3 (0.744)
  - 0001045810-26-000021 1 #1 (0.741)
  - 0001045810-25-000228 EX-99.1 #3 (0.736)
- `multi-02` recall@5 0.00: How exposed are Apple and Johnson & Johnson to trade barriers?
  - 0000200406-26-000016 1A #6 (0.693)
  - 0000320193-26-000005 EX-99.1 #2 (0.673)
  - 0000320193-26-000018 EX-99.1 #2 (0.672)
- `multi-03` recall@5 0.50: How quickly are the cloud businesses of Amazon and Microsoft growing?
  - 0001193125-26-323660 7 #1 (0.775)
  - 0001018724-26-000002 EX-99.1 #2 (0.760)
  - 0001104659-26-041034 EX-99.1 #16 (0.744)
- `multi-04` recall@5 0.50: What are Amazon and Microsoft saying about spending on AI data centres?
  - 0001018724-26-000002 EX-99.1 #2 (0.762) relevant
  - 0001104659-26-041034 EX-99.1 #8 (0.743)
  - 0001104659-26-021050 EX-99.1 #2 (0.742)
- `multi-05` recall@5 0.00: How are JPMorgan and P&G handling shareholder payouts lately?
  - 0001628280-26-008131 1 #0 (0.719)
  - 0001193125-26-242018 EX-99.1 #1 (0.718)
  - 0001628280-26-065582 EX-99.1 #15 (0.713)
- `multi-06` recall@5 0.00: Did Exxon or Coca-Cola report operational disruptions this year?
  - 0001628280-26-027723 EX-99.1 #35 (0.684)
  - 0001628280-26-049922 EX-99.1 #48 (0.684)
  - 0001628280-26-067403 EX-99.1 #48 (0.683)
