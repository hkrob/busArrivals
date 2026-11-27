#!/usr/bin/env python3
"""Builds the app's stop list from the Hong Kong government's bus feeds (DATA.GOV.HK).

KMB/LWB publish every stop in one call. Citybus has no such list, so it is built from
route -> route-stop -> stop (about 3,300 small requests). Doing that once a day here saves
every phone from doing it on first launch.

Output (gzipped JSON) matches what the app parses (app/src/main/java/app/busarrivals/data/StopIndex.kt):
{"version":1,"builtAt":<ms>,"kmb":[stop...],"ctb":{"stops":[stop...],"routes":{stopId:[route...]}}}
where stop = {"co":"KMB"|"CTB","id":..,"name":{"en":..,"tc":..},"lat":..,"lon":..}

Exits non-zero (and writes nothing) if the result looks wrong, so a broken feed never replaces a good list.
"""
import gzip
import json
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


def route_key(r: str):
    import re
    p, n, s = re.match(r"^([A-Z]*)(\d*)(.*)$", r.upper()).groups()
    return (p != "", p, int(n) if n else 10**9, s)


def main(out: str) -> int:
    kmb = [s for s in (stop("KMB", o) for o in get(f"{KMB}/stop")["data"]) if s]

    routes = sorted({r["route"] for r in get(f"{CTB}/route/CTB")["data"] if r.get("route")})
    calls = [(r, d) for r in routes for d in ("inbound", "outbound")]
    by_stop: dict[str, set] = {}
    failed = 0
    with ThreadPoolExecutor(8) as pool:
        def route_stops(rd):
            try:
                return rd[0], get(f"{CTB}/route-stop/CTB/{rd[0]}/{rd[1]}")["data"]
            except RuntimeError:
                return rd[0], None
        for route, rows in pool.map(route_stops, calls):
            if rows is None:
                failed += 1
                continue
            for row in rows:
                by_stop.setdefault(row["stop"], set()).add(route)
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
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "stops-v1.json.gz"))
