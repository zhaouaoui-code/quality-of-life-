#!/bin/bash
# Lets the real server open a world of the last release with the newest version. Only for GitHub Actions, where the server is downloaded.
#
#   old-world/run.sh worlds <jar of the old version> <jar of the new one> [<jar of another mod>]
#   old-world/run.sh client <jar of the old version> <jar of the new one>
#   old-world/run.sh new_land <jar of the old version> <jar of the new one>
#   old-world/run.sh ticks <jar of the old version> <jar of the new one>
#
# The first two need about ten minutes, the others half an hour or more. They print the middle one of several rounds for each version, all
# rounds in brackets, and in what parts of the mod the time goes.
#
# "new_land" makes the same land with both versions, also around the places where only the new one puts a building or a cave, all at once
# and then chunk by chunk ("_walk"). "without_colories" is the new version without them, so how much faster that is shows what they cost.
#
# "ticks" opens land that is already there, with the creatures that already live in it. "in_its_own_land" stands at the same places
# of a world that the new version made, so there the new buildings are.
#
# Of what the server says, only the lines of the small mod "old-world" and problems are printed.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
PART=$1 OLD=$2 NEW=$3 MORE=${4:-}
WORK=$HERE/build/run
SERVER=$WORK/server
FILES=$WORK/files
LOGS=$WORK/logs
OURS='quality_of_life|qualityoflife|qualityOfLife|villagers_and_buckets|villagersandbuckets'
SEED=${SEED:-1111112}
FAILED=0

property() {
	sed -n "s/^$1=//p" "$HERE/gradle.properties"
}

prepare() {
	rm -rf "$WORK"
	mkdir -p "$SERVER/mods" "$FILES" "$LOGS"
	local meta=https://meta.fabricmc.net/v2/versions
	local installer
	installer=$(curl -sSfL --retry 8 --retry-all-errors $meta/installer | python3 -c 'import json, sys; print(next(v["version"] for v in json.load(sys.stdin) if v["stable"]))')
	curl -sSfL --retry 8 --retry-all-errors -o "$SERVER/server.jar" "$meta/loader/$(property minecraft_version)/$(property loader_version)/$installer/server/jar" || exit 1
	echo "eula=true" > "$SERVER/eula.txt"
	cat > "$SERVER/server.properties" <<-PROPERTIES
		level-seed=$SEED
		online-mode=false
		server-ip=127.0.0.1
		difficulty=normal
		max-tick-time=-1
		pause-when-empty-seconds=-1
		spawn-protection=0
		view-distance=8
		simulation-distance=8
	PROPERTIES
}

# serve <name of the log> <part> <jar> <world> [<option of Java>...]
serve() {
	local name=$1 part=$2 jar=$3 world=$4
	shift 4
	rm -rf "$SERVER/mods"
	mkdir -p "$SERVER/mods" "$WORK/$world"
	cp "$HERE"/build/mods/*.jar "$jar" ${MORE:+"$MORE"} "$SERVER/mods/"
	mv "$WORK/$world" "$SERVER/world"
	echo "== $name: $(basename "$jar") and the world \"$world\""
	local start=$SECONDS
	(cd "$SERVER" && timeout -k 20 1500 java -Xms4G -Xmx7G "$@" -Doldworld.do="$part" -Doldworld.files="$FILES" -jar server.jar nogui < /dev/null > "$LOGS/$name.txt" 2>&1)
	local status=$?
	mv "$SERVER/world" "$WORK/$world"
	grep -o 'PLAYTHROUGH .*' "$LOGS/$name.txt"
	grep -oE '\bat (.*/)?(oldworld|qualityoflife|villagersandbuckets)\..*|Caused by.*|Exception in.*|---- Minecraft Crash.*' "$LOGS/$name.txt" | awk '!seen[$0]++' | head -40
	echo "PLAYTHROUGH note $name: $(grep -o 'Done ([0-9.]*s)' "$LOGS/$name.txt" | head -1), $((SECONDS - start)) s in all, it ended with $status"

	if [ $status -ne 0 ] || ! grep -q 'PLAYTHROUGH ok all steps are done' "$LOGS/$name.txt"; then
		wrong "$name did not come to its end"
		tail -5 "$LOGS/$name.txt" | cut -c1-300
	fi

	grep -q 'PLAYTHROUGH wrong: ' "$LOGS/$name.txt" && FAILED=1
}

wrong() {
	echo "PLAYTHROUGH wrong: $1"
	FAILED=1
}

# Warnings and errors, without the time.
problems() {
	grep -E '/(WARN|ERROR|FATAL)\]|[Uu]nknown|[Mm]issing' "$LOGS/$1.txt" | grep -v 'PLAYTHROUGH' | sed -E 's/^\[[0-9:.]+\] ?//' | sort -u
}

# compare_logs <log> <log of the old version> <"wrong" or "note">
compare_logs() {
	local lines
	lines=$(comm -23 <(problems "$1") <(problems "$2"))
	grep -m 25 -E "$OURS" <<< "$lines" | while read -r line; do echo "PLAYTHROUGH $3 in the log of $1: ${line:0:500}"; done
	[ "$3" = "wrong:" ] && grep -qE "$OURS" <<< "$lines" && FAILED=1
	grep -vE "$OURS|^$" <<< "$lines" | sed 12q | while read -r line; do echo "PLAYTHROUGH note other lines in the log of $1: ${line:0:300}"; done
	echo "PLAYTHROUGH measured $(problems "$1" | wc -l) problems in the log of $1, $(problems "$2" | wc -l) in that of $2, $(problems "$1" | grep -cE "$OURS") of $1 name the mod"
}

worlds() {
	serve scout scout "$NEW" fresh
	serve scout-again scout "$NEW" other
	serve fill fill "$OLD" world
	problems fill | grep -m 10 -E "$OURS" | while read -r line; do echo "PLAYTHROUGH note in the log of fill: ${line:0:400}"; done
	cp -r "$WORK/world" "$WORK/copy"
	serve control control "$OLD" copy
	serve open open "$NEW" world
	compare_logs open control wrong:

	for picture in "$FILES"/pictures/*.png; do
		base64 -w 3000 "$picture" | sed "s|^|IMG $(basename "$picture" .png) |"
	done

	serve again again "$NEW" world
	compare_logs again control wrong:
	serve back back "$OLD" world
	compare_logs back control note
}

# A server makes the world, and the real game opens it. What it does there is in OldWorldPlaythroughTest.
client() {
	serve fill fill "$OLD" world
	echo "== client: $(basename "$NEW") and the world \"world\""
	(cd "$HERE/.." && PLAYTHROUGH_PART="old world" OLD_WORLD="$WORK/world" ./gradlew runProductionClientGameTest > "$LOGS/client.txt" 2>&1)
	local status=$?
	grep -o 'PLAYTHROUGH .*' "$LOGS/client.txt"
	compare_logs client fill wrong:

	if [ $status -ne 0 ] || ! grep -q 'PLAYTHROUGH ok: everything is still there the second time' "$LOGS/client.txt"; then
		wrong "the game did not come to its end"
		grep -E "^(FAILURE|\* What went wrong|> )|Exception in|Caused by" "$LOGS/client.txt" | head -12
	fi

	for picture in "$HERE"/../build/run/clientGameTest/screenshots/*.png; do
		convert "$picture" -quality 85 "$WORK/picture.jpg"
		base64 -w 3000 "$WORK/picture.jpg" | sed "s|^|IMG $(basename "$picture" .png) |"
	done
}

new_land() {
	serve sites sites "$NEW" fresh
	rm -rf "$WORK/fresh"

	# For one run only: the same commit, with the old search for corn mazes and ferrite caves.
	git -C "$HERE/.." fetch --depth 1 origin bd712be01a326b4ef854579b52ca17a229c9ed67
	local before=$WORK/before code=src/main/java/qualityoflife
	git -C "$HERE/.." worktree add --detach "$before" HEAD
	rm -rf "$before/$code/corn/CornMazeStructure.java" "$before/$code/building/LandColumns.java" "$before/$code/ferrite/CaveRuns.java" "$before/src/main/resources/data/quality_of_life/worldgen/structure_set"
	git -C "$before" checkout bd712be01a326b4ef854579b52ca17a229c9ed67 -- $code/corn/CornMazeStructure.java $code/ferrite/CavePlan.java $code/ferrite/FerriteCaveStructure.java $code/ferrite/Tunnels.java src/main/resources/data/quality_of_life/worldgen/structure_set || exit 1
	(cd "$before" && chmod +x gradlew && for pause in 20 60 180 300 0; do ./gradlew assemble > "$LOGS/before.txt" 2>&1 && break; sleep $pause; done)
	before=$(ls "$before"/build/libs/*.jar | grep -v sources) || exit 1
	unzip -l "$before" | grep -E 'structure_set/|CaveRuns|LandColumns'
	local versions=(1.11.1 before after without_corn_mazes without_ferrite_caves)

	for round in 0 1 2 3 4; do
		for turn in 0 1 2 3 4; do
			local version=${versions[$(((round + turn) % 5))]} jar=$NEW set=nothing
			[ $version = 1.11.1 ] && jar=$OLD
			[ $version = before ] && jar=$before
			[ $version = without_corn_mazes ] && set=villages_corn_mazes
			[ $version = without_ferrite_caves ] && set=ferrite_caves
			rm -rf "$WORK/land"
			without $set "$WORK/land"
			serve "land-$version-$round" land "$jar" land "-Doldworld.name=$version"
		done
	done

	echo "== All five"
	sort -s -k1,1 "$FILES/times.txt" > "$FILES/sorted.txt"
	java "$HERE/Times.java" "$FILES/sorted.txt"
}

ticks() {
	serve sites sites "$NEW" fresh
	rm -rf "$WORK/fresh"
	serve settle-old settle "$OLD" settled-old
	serve settle-new settle "$NEW" settled-new

	for round in 1 2 3; do
		for turn in $([ $((round % 2)) = 1 ] && echo old new own || echo own new old); do
			local jar=$NEW world=settled-old name=()
			[ $turn = old ] && jar=$OLD
			[ $turn = own ] && world=settled-new && name=("-Doldworld.name=in_its_own_land")
			cp -r "$WORK/$world" "$WORK/ticks"
			serve "ticks-$turn-$round" ticks "$jar" ticks "${name[@]}"
			rm -rf "$WORK/ticks"
		done
	done

	echo "== Both versions"
	java "$HERE/Times.java" "$FILES/times.txt"
	watch ticks settled-new
}

# watch <part> <world>: in what parts of the mod the time goes. Watching it makes everything slower, so these times don't count.
watch() {
	rm -f "$FILES/spans.txt"
	serve "$1-watched" $1 "$NEW" "$2" -XX:FlightRecorderOptions=stackdepth=256 "-XX:StartFlightRecording=filename=$WORK/watched.jfr,settings=profile,dumponexit=true"
	java "$HERE/Samples.java" "$WORK/watched.jfr" "$FILES/spans.txt"
}

# without <name of a structure set> <new world>: a data pack that takes it away.
without() {
	local pack=$2/datapacks/without
	mkdir -p "$pack/data/quality_of_life/worldgen/structure_set"
	echo '{"pack": {"description": "Without '$1'", "min_format": [121, 0], "max_format": [121, 0]}}' > "$pack/pack.mcmeta"

	if [ $1 != nothing ]; then
		echo '{"structures": [], "placement": {"type": "minecraft:random_spread", "spacing": 34, "separation": 8, "salt": 1}}' > "$pack/data/quality_of_life/worldgen/structure_set/$1.json"
	fi
}

prepare
$PART
[ $FAILED = 0 ] && echo "PLAYTHROUGH ok $PART" || { echo "Something is wrong, see above"; exit 1; }
