#!/bin/sh
# The catalogue for the app (catalog.js), written to state/catalog/ where the server serves it as /catalog/.
# From pi's crontab on 9c98, after the nightly crawl (04:00) and the backup (04:30):
#   10 5 * * * $HOME/tommytube/deploy/catalog.sh >> $HOME/tommytube/state/catalog.log 2>&1
# A one-off container beside the running server (SQLite WAL lets both read).
set -eu
cd "$(dirname "$0")/.."
date
docker compose run --rm --no-deps -T tommytube deno run --frozen --allow-read=. --allow-write=./state catalog.js ./state/catalog
