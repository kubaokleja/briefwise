# quant

Python batch code for Briefwise (Python 3.12+, `uv`). Java owns the database schema.

## Price download

```bash
uv run python -m briefwise_quant.prices --start 2021-10-18 --end 2026-12-30 --out <directory>
```

The pipeline downloads the full history each run, because an adjusted close rewrites past prices
([ADR 0043](../docs/decisions/0043-price-refresh.md)).

## Windows with Avast HTTPS scanning (local only)

`uv` needs `UV_SYSTEM_CERTS=1`. The price download uses `curl`, which has its own certificate list and then fails with
`No data returned for: ...`. Export the Windows root certificates to a PEM file once (PowerShell) and point `curl` at it:

```powershell
$pem = "$env:USERPROFILE\win-roots.pem"
$lines = foreach ($c in Get-ChildItem Cert:\LocalMachine\Root, Cert:\CurrentUser\Root) {
    '-----BEGIN CERTIFICATE-----'
    [Convert]::ToBase64String($c.RawData, 'InsertLineBreaks')
    '-----END CERTIFICATE-----'
}
[IO.File]::WriteAllLines($pem, $lines)
$env:CURL_CA_BUNDLE = $pem
$env:UV_SYSTEM_CERTS = "1"
```

The file contains only public certificates. Keep it outside the repository. CI and GitHub Actions need none of this.

## Daily batch

```bash
uv run python -m briefwise_quant.batch --dry-run   # print the forecasts, write nothing
uv run python -m briefwise_quant.batch             # write risk_forecasts and quant_runs
```

Both read prices from the database. The connection comes from `NEON_JDBC_URL` (a `jdbc:postgresql://host/db` URL, also
for a local database), `NEON_DB_USER` and `NEON_DB_PASSWORD`. The schema must already be migrated by the app.
