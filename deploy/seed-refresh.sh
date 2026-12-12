#!/bin/sh
# Refresh the seed (seed/found.json.gz: the songs the Pi has verified, for new installations) from the running
# installation. From the development machine, in the repository:
#   deploy/seed-refresh.sh [host]        then look at `git status` and commit
# Now and then, not often: every refresh stays in git history (12.9 MB at 111k songs).
#
# In a one-off container (the server keeps going; SQLite WAL lets both read), written to /tmp on the host so its
# git tree stays clean for `git pull`. Not `docker compose exec`: seed/ is in the image, not on the volume.
set -eu
HOST="${1:-172.16.172.2}"
cd "$(dirname "$0")/.."
ssh "$HOST" 'mkdir -p /tmp/ttseed && cd ~/tommytube && docker compose run --rm --no-deps -T \
  -v /tmp/ttseed:/app/seed tommytube deno run --allow-read=. --allow-write=./seed,./state seed.js'
scp "$HOST":/tmp/ttseed/found.json.gz seed/
ssh "$HOST" rm -rf /tmp/ttseed
gzip -t seed/found.json.gz
ls -l seed/found.json.gz
