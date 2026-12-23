#!/bin/bash
# drehen.sh E03 – übersetzt die Regie und filmt eine Folge (Linux, Xvfb mit 3072 x 1728, JDK 21, Schrift Selawik)
set -e
export LC_ALL=C.UTF-8
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
E=$1; e=${E,,}
HIER=$(cd "$(dirname "$0")" && pwd); STUDIO=$(cd "$HIER/../.." && pwd)
ZIEL=${FILM_ZIEL:-$HIER}/$e; KL=${FILM_KLASSEN:-/tmp/film-klassen}; HEIM=${FILM_HEIM:-/home/daniel}
cd "$STUDIO"; mkdir -p "$KL" "$ZIEL"
javac -encoding UTF-8 -nowarn -d "$KL" -cp "lib/*" $(find src test -name '*.java')
(cd src && tar cf - $(find . -type f ! -name '*.java')) | tar xf - -C "$KL"
rm -rf "$ZIEL/platten" "$HEIM/.ordstudio" "$HEIM/Dokumente/Küstenarchiv"; mkdir -p "$HEIM"/{Desktop,Dokumente,Bilder,Downloads}
java -Dsun.java2d.uiScale=2 -Xmx4g -Duser.home="$HEIM" -Dfilm.ziel="$ZIEL" -Dfilm.heim="$HEIM" -Dfilm.schrift=Selawik -Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Duser.language=de -Duser.country=DE -cp "lib/*:$KL" com.dan.ordstudio.Film$E
[ -f "$ZIEL/detailblatt.pdf" ] && pdftoppm -r 220 -png "$ZIEL/detailblatt.pdf" "$ZIEL/pdf" || true
