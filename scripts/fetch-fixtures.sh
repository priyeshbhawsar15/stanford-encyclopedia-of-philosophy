#!/usr/bin/env bash
# Downloads a few real SEP pages for local extractor tests.
# They are git-ignored: SEP content must never be committed or redistributed.
set -euo pipefail
out="$(dirname "$0")/../app/src/test/resources/sep"
mkdir -p "$out"
ua="PhilosophyReader/1.0 (personal reader; dev fixtures)"
get() { curl -sSfL -A "$ua" -o "$out/$2" "https://plato.stanford.edu/$1"; echo "fetched $2"; sleep 5; }
[ -f "$out/supervenience.html" ] || get entries/supervenience/ supervenience.html
[ -f "$out/supervenience-appendix.html" ] || get entries/supervenience/appendix.html supervenience-appendix.html
[ -f "$out/logic-modal.html" ] || get entries/logic-modal/ logic-modal.html
[ -f "$out/kant-moral.html" ] || get entries/kant-moral/ kant-moral.html
get entries/frege/ frege.html
get entries/frege/notes.html frege-notes.html
get "search/searcher.py?query=supervenience" search-supervenience.html
get rss/sep.xml rss.xml
get contents.html contents.html
