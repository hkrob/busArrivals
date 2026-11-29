#!/usr/bin/env python3
"""Builds the app's stop list from the Hong Kong government's bus feeds (DATA.GOV.HK).

KMB/LWB publish every stop in one call. Citybus has no such list, so it is built from
route -> route-stop -> stop (about 3,300 small requests). Doing that once a day here saves
every phone from doing it on first launch.

Output (gzipped JSON) matches what the app parses (app/src/main/java/app/busarrivals/data/StopIndex.kt):
{"version":1,"builtAt":<ms>,"kmb":[stop...],"ctb":{"stops":[stop...],"routes":{stopId:[route...]}}}
where stop = {"co":"KMB"|"CTB","id":..,"name":{"en":..,"tc":..},"lat":..,"lon":..}

Exits non-zero (and writes nothing) if the result looks wrong, so a broken feed never replaces a good list.

It also writes the joint-route table (default joint-v1.json.gz) for routes KMB and Citybus run together, such as 619:
{"version":1,"builtAt":<ms>,"routes":{route:{"KMB":{dir:{stopId:[partnerDir,partnerStopId]}},"CTB":{...}}}}
Each company's buses are only in its own feed, so at a stop on a joint route the apps also ask the paired stop of the
other company and merge the times. Matching route numbers isn't enough: KMB's 1 and Citybus's 1 are different routes,
and the companies can number the directions the opposite way. A stop is paired only with a stop on one direction of the
other company's route that is close by AND whose neighbours line up in the same order; the stop across the road is on
the other direction, so it never lines up. Anything going wrong here skips the joint file, never the stop list.
"""
import gzip
import json
import math
import sys
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor

KMB = "https://data.etabus.gov.hk/v1/transport/kmb"
CTB = "https://rt.data.gov.hk/v2/transport/citybus"
UA = {"User-Agent": "BusArrivals-stop-builder (+https://github.com/hkrob/busArrivals)"}

# Sanity floors: today there are ~6,700 KMB and ~2,600 Citybus stops.
MIN_KMB = 4000
MIN_CTB = 1500

# Joint routes: today about 90 route numbers. Below this, something is wrong and the file isn't written.
MIN_JOINT = 40
NEAR_M = 200        # a paired stop is at most this far away (most are 3-50 m; a few stands are 100-150 m apart)
LOOKAHEAD = 4       # neighbours must line up within this many stops of each other
MIN_PAIRED = 0.5    # a direction counts as joint when at least this share of its stops pair up
MIN_SECOND_DIR = 0.25  # a second partner direction is kept only when it covers this share of the pairs (circular routes)


def get(url: str, tries: int = 4):
    for attempt in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
                return json.load(r)
        except Exception as e:  # noqa: BLE001 - retried, then reported
            if attempt == tries - 1:
                raise RuntimeError(f"{url}: {e}") from e
            time.sleep(1.5 * (attempt + 1))


def stop(co: str, o: dict):
    try:
        lat, lon = float(o["lat"]), float(o["long"])
    except (KeyError, TypeError, ValueError):
        return None
    if not (22.0 <= lat <= 22.7 and 113.7 <= lon <= 114.6) or not o.get("stop"):
        return None
    return {"co": co, "id": o["stop"], "name": {"en": (o.get("name_en") or "").strip(), "tc": (o.get("name_tc") or "").strip()},
            "lat": round(lat, 6), "lon": round(lon, 6)}


def metres(a, b) -> float:
    lat = math.radians((a[0] + b[0]) / 2)
    return math.hypot((a[0] - b[0]) * 111_320, (a[1] - b[1]) * 111_320 * math.cos(lat))


def pair_direction(host: list, other: list) -> dict:
    """host, other: [(stopId, (lat, lon))] in route order. Returns {hostStopId: (otherStopId, metres)} for the host
    stops that have a nearby stop on [other] whose neighbours line up in the same order."""
    near = []
    for _, hp in host:
        best = min(range(len(other)), key=lambda j: metres(hp, other[j][1]))
        d = metres(hp, other[best][1])
        near.append((best, d) if d <= NEAR_M else None)

    def confirmed(k: int) -> bool:
        j = near[k][0]
        # The next host stop that maps somewhere else should be a little further along; or the previous one a little before.
        for step in (1, -1):
            i = k + step
            while 0 <= i < len(near) and near[i] is not None and near[i][0] == j:
                i += step
            if 0 <= i < len(near) and near[i] is not None and 0 < (near[i][0] - j) * step <= LOOKAHEAD:
                return True
        return False

    return {host[k][0]: (other[near[k][0]][0], near[k][1]) for k in range(len(host)) if near[k] is not None and confirmed(k)}


def pair_route(host_dirs: dict, other_dirs: dict) -> dict:
    """{dir: [(stopId, pos)]} for each company. Returns {hostDir: {hostStopId: [otherDir, otherStopId]}}."""
    out = {}
    for hd, host in host_dirs.items():
        if len(host) < 2:
            continue
        best: dict = {}
        for od, other in other_dirs.items():
            if len(other) < 2:
                continue
            for sid, (oid, d) in pair_direction(host, other).items():
                if sid not in best or d < best[sid][2]:
                    best[sid] = (od, oid, d)
        # A direction normally pairs with one direction of the other company. A stop or two paired the other way are
        # where both directions pass the same stops (an estate loop, a terminus): those buses head the other way, so
        # they're dropped. A real second direction (a circular route one company splits in two, like 110) is kept.
        counts: dict = {}
        for od, _, _ in best.values():
            counts[od] = counts.get(od, 0) + 1
        keep = {od for od, n in counts.items() if n == max(counts.values()) or n >= MIN_SECOND_DIR * len(best)} if best else set()
        best = {sid: v for sid, v in best.items() if v[0] in keep}
        if len(best) >= max(2, MIN_PAIRED * len(host)):
            out[hd] = {sid: [od, oid] for sid, (od, oid, _) in best.items()}
    return out


def build_joint(kmb_stops: list, ctb_stops: list, ctb_route_stops: dict) -> dict:
    """ctb_route_stops: {(route, "O"|"I"): [stopId in order]}."""
    pos = {("KMB", x["id"]): (x["lat"], x["lon"]) for x in kmb_stops}
    pos.update({("CTB", x["id"]): (x["lat"], x["lon"]) for x in ctb_stops})
    kmb_rs: dict = {}
    for row in get(f"{KMB}/route-stop")["data"]:
        if str(row.get("service_type")) == "1":  # the normal service; special departures follow the same road
            kmb_rs.setdefault((row["route"], row["bound"]), []).append((int(row["seq"]), row["stop"]))

    def dirs(co: str, lists: dict, route: str) -> dict:
        return {d: [(sid, pos[(co, sid)]) for sid in ids if (co, sid) in pos] for (r, d), ids in lists.items() if r == route}

    kmb_lists = {k: [sid for _, sid in sorted(v)] for k, v in kmb_rs.items()}
    routes = {}
    for route in sorted({r for r, _ in kmb_lists} & {r for r, _ in ctb_route_stops}, key=route_key):
        k, c = dirs("KMB", kmb_lists, route), dirs("CTB", ctb_route_stops, route)
        entry = {co: p for co, p in (("KMB", pair_route(k, c)), ("CTB", pair_route(c, k))) if p}
        if "KMB" in entry and "CTB" in entry:
            routes[route] = entry
    return routes


def route_key(r: str):
    import re
    p, n, s = re.match(r"^([A-Z]*)(\d*)(.*)$", r.upper()).groups()
    return (p != "", p, int(n) if n else 10**9, s)


def main(out: str, joint_out: str) -> int:
    kmb = [s for s in (stop("KMB", o) for o in get(f"{KMB}/stop")["data"]) if s]

    routes = sorted({r["route"] for r in get(f"{CTB}/route/CTB")["data"] if r.get("route")})
    calls = [(r, d) for r in routes for d in ("inbound", "outbound")]
    by_stop: dict[str, set] = {}
    ctb_route_stops: dict = {}
    failed = 0
    with ThreadPoolExecutor(8) as pool:
        def route_stops(rd):
            try:
                return rd, get(f"{CTB}/route-stop/CTB/{rd[0]}/{rd[1]}")["data"]
            except RuntimeError:
                return rd, None
        for (route, bound), rows in pool.map(route_stops, calls):
            if rows is None:
                failed += 1
                continue
            for row in rows:
                by_stop.setdefault(row["stop"], set()).add(route)
            ctb_route_stops[(route, "I" if bound == "inbound" else "O")] = [r["stop"] for r in sorted(rows, key=lambda r: int(r["seq"]))]
        if failed > len(calls) * 0.05:
            print(f"too many route-stop failures: {failed}/{len(calls)}", file=sys.stderr)
            return 1

        def stop_detail(sid):
            try:
                return stop("CTB", get(f"{CTB}/stop/{sid}")["data"])
            except RuntimeError:
                return None
        ctb = [s for s in pool.map(stop_detail, sorted(by_stop)) if s]

    if len(kmb) < MIN_KMB or len(ctb) < MIN_CTB:
        print(f"suspiciously few stops: kmb={len(kmb)} ctb={len(ctb)}", file=sys.stderr)
        return 1

    known = {s["id"] for s in ctb}
    index = {
        "version": 1,
        "builtAt": int(time.time() * 1000),
        "kmb": kmb,
        "ctb": {"stops": ctb, "routes": {k: sorted(v, key=route_key) for k, v in sorted(by_stop.items()) if k in known}},
    }
    data = gzip.compress(json.dumps(index, ensure_ascii=False, separators=(",", ":")).encode(), 9)
    with open(out, "wb") as f:
        f.write(data)
    print(f"kmb={len(kmb)} ctb={len(ctb)} routes={len(routes)} route-stop-failures={failed} bytes={len(data)}")

    # The joint-route table is extra: if it fails, the stop list above still goes out and the apps carry on without it.
    try:
        joint = build_joint(kmb, ctb, ctb_route_stops)
        if len(joint) < MIN_JOINT:
            raise RuntimeError(f"only {len(joint)} joint routes (expected at least {MIN_JOINT})")
        jdata = gzip.compress(json.dumps({"version": 1, "builtAt": index["builtAt"], "routes": joint},
                                         ensure_ascii=False, separators=(",", ":")).encode(), 9)
        with open(joint_out, "wb") as f:
            f.write(jdata)
        print(f"joint routes={len(joint)} bytes={len(jdata)}")
    except Exception as e:  # noqa: BLE001 - reported, and the stop list is unaffected
        print(f"::warning::joint-route table skipped: {e}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "stops-v1.json.gz",
                  sys.argv[2] if len(sys.argv) > 2 else "joint-v1.json.gz"))
