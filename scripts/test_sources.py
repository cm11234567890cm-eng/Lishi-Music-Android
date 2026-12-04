#!/usr/bin/env python3
"""Probe public search endpoints and decode short samples from matching audio URLs."""
import argparse
import concurrent.futures
import datetime
import json
import pathlib
import re
import subprocess
import tempfile
import time
import urllib.parse

AGENT = "LishiMusicAndroid/0.2 (https://github.com/cm11234567890cm-eng/Lishi-Music-Android)"
AUDIUS = "https://api.audius.co/v1/"
COMMONS = ("https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2"
           "&generator=search&gsrnamespace=6&gsrlimit=15&prop=imageinfo"
           "&iiprop=url%7Cmime%7Cextmetadata&iiextmetadatafilter=LicenseShortName%7CLicenseUrl%7CArtist")
OPENVERSE = "https://api.openverse.org/v1/audio/?category=music&page_size=15"


def request(address, target, *, sample=False, follow=True):
    args = ["curl", "-sSL" if follow else "-sS", "--connect-timeout", "8", "--max-time", "18", "--retry", "0",
            "--proto", "=https", "--proto-redir", "=https", "--user-agent", AGENT,
            "-o", str(target), "-w", "%{http_code}\t%{time_total}\t%{content_type}"]
    if sample:
        args += ["--range", "0-1048575", "--max-filesize", "10485760"]
    result = subprocess.run(args + [address], capture_output=True, text=True)
    status, duration, mime = result.stdout.split("\t", 2)
    return {"http": int(status), "ms": int(float(duration) * 1000),
            "mime": mime, "error": result.stderr.strip(), "curl_exit": result.returncode}


def candidates(source, payload, query):
    if source == "Audius":
        for song in payload.get("data", []):
            track_id = song.get("id", "")
            permalink = song.get("permalink", "")
            if (not re.fullmatch("[a-zA-Z0-9]+", track_id) or not permalink.startswith("/")
                or permalink.startswith("//") or song.get("is_stream_gated") or song.get("is_unlisted")
                or not song.get("is_available", True) or song.get("stream_conditions")
                or not (song.get("access") or {}).get("stream", True)):
                continue
            yield song["title"], AUDIUS + f"tracks/{track_id}/stream", "公开在线播放"
    elif source == "Wikimedia Commons":
        for row in sorted(payload.get("query", {}).get("pages", []), key=lambda row: row.get("index", 0)):
            info = (row.get("imageinfo") or [{}])[0]
            if not (info.get("mime", "").startswith("audio/") or info.get("mime") == "application/ogg"):
                continue
            metadata = info.get("extmetadata", {})
            license_name = metadata.get("LicenseShortName", {}).get("value", "")
            if not re.fullmatch(r"CC BY(?:-SA)? [1-4]\.[05]|CC0(?: 1\.0)?|Public domain", license_name, re.I):
                continue
            artist = metadata.get("Artist", {}).get("value", "")
            if re.search(r"[\u3400-\u9fff]", query) and query not in row["title"] and query not in artist:
                continue
            if all(info.get(k, "").startswith("https://") for k in ("url", "descriptionurl")) and (
                metadata.get("LicenseUrl", {}).get("value", "").startswith("https://")):
                yield row["title"], info["url"], license_name
    else:
        licenses = {"cc0", "pdm", "by", "by-sa", "by-nc", "by-nc-sa", "by-nd", "by-nc-nd"}
        for row in payload.get("results", []):
            if row.get("license") in licenses and all(str(row.get(k, "")).startswith("https://")
                    for k in ("url", "license_url", "foreign_landing_url")):
                yield row.get("title"), row["url"], row["license"]


def probe(source, query):
    encoded = urllib.parse.quote_plus
    address = {
        "Audius": AUDIUS + "tracks/search?limit=15&query=" + encoded(query),
        "Wikimedia Commons": COMMONS + "&gsrsearch=" + encoded(query + " filetype:audio"),
        "Openverse": OPENVERSE + "&q=" + encoded(query),
    }[source]
    with tempfile.TemporaryDirectory() as tmp:
        path = pathlib.Path(tmp) / "response"
        record = {"source": source, "query": query, "search": request(address, path), "samples": []}
        try:
            rows = list(candidates(source, json.loads(path.read_bytes()), query)) if record["search"]["http"] == 200 else []
        except (ValueError, KeyError, OSError) as exc:
            record["parse_error"] = str(exc)
            rows = []
        record["eligible_results"] = len(rows)
        for title, url, license_name in rows[:2]:
            audio = pathlib.Path(tmp) / "audio"
            audio.unlink(missing_ok=True)
            sample = {"title": title, "license": license_name, **request(url, audio, sample=True)}
            sample["decoded"] = False
            if sample["http"] in (200, 206) and audio.exists():
                try:
                    decoded = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-xerror",
                                              "-i", str(audio), "-map", "0:a:0", "-t", "2",
                                              "-f", "s16le", "-"], capture_output=True, timeout=12)
                    sample["decoded"] = decoded.returncode == 0 and len(decoded.stdout) > 0
                    if decoded.returncode:
                        sample["decode_error"] = decoded.stderr.decode(errors="replace").strip()
                except subprocess.TimeoutExpired:
                    sample["decode_error"] = "audio decode timed out"
            record["samples"].append(sample)
        return record


def probe_chart(country):
    url = f"https://rss.marketingtools.apple.com/api/v2/{country}/music/most-played/100/songs.json"
    with tempfile.TemporaryDirectory() as tmp:
        path = pathlib.Path(tmp) / "chart.json"
        record = {"country": country, "url": url, "response": request(url, path, follow=False)}
        try:
            feed = json.loads(path.read_bytes())["feed"]
            rows = feed["results"]
            record.update({"returned_country": feed.get("country"), "count": len(rows),
                           "updated": feed.get("updated"),
                           "valid": record["response"]["http"] == 200 and
                                    str(feed.get("country")).lower() == country and
                                    isinstance(rows, list) and 0 < len(rows) <= 100})
        except (ValueError, KeyError, OSError, TypeError) as exc:
            record.update({"valid": False, "error": str(exc)})
        return record


def probe_added_sources():
    results = {}
    with tempfile.TemporaryDirectory() as tmp:
        path = pathlib.Path(tmp) / "response.json"
        for country in ("ZA", "CN", "US"):
            try:
                url = "https://de1.api.radio-browser.info/json/stations/search?hidebroken=true&order=votes&reverse=true&limit=50&countrycode=" + country
                status = request(url, path, follow=False)
                rows = json.loads(path.read_bytes()) if status["http"] == 200 else []
                results["radio_directory_" + country] = {"response": status, "count": len(rows),
                    "valid": isinstance(rows, list) and len(rows) > 0 and all(r.get("countrycode") == country for r in rows)}
            except Exception as exc:
                results["radio_directory_" + country] = {"valid": False, "error": str(exc)}
        try:
            q = 'collection:netlabels AND mediatype:audio AND (title:"ambient" OR creator:"ambient")'
            url = "https://archive.org/advancedsearch.php?" + urllib.parse.urlencode({"q": q, "fl[]": "identifier", "rows": 6, "page": 1, "output": "json"})
            status = request(url, path, follow=False)
            rows = json.loads(path.read_bytes())["response"]["docs"] if status["http"] == 200 else []
            results["archive_search"] = {"response": status, "count": len(rows), "valid": bool(rows)}
            examples = []
            for row in rows[:6]:
                ident = row.get("identifier", "")
                if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,99}", ident) or ".." in ident:
                    continue
                try:
                    reply = request("https://archive.org/metadata/" + ident, path, follow=False)
                    if reply["http"] != 200: continue
                    item = json.loads(path.read_bytes())
                    m = item.get("metadata", {})
                    rights = m.get("licenseurl", "")
                    if not isinstance(rights, str) or not re.fullmatch(r"https?://creativecommons\.org/(?:publicdomain/zero/1\.0|licenses/(?:by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/(?:1\.0|2\.0|2\.5|3\.0|4\.0))/?", rights):
                        continue
                    if str(m.get("access-restricted-item", "")).lower() not in ("", "false", "0"): continue
                    for f in item.get("files", []):
                        name = f.get("name", "")
                        if not name.lower().endswith(".mp3") or any(x in name for x in ("/", "\\", "..")) or str(f.get("private", "")).lower() not in ("", "false", "0"): continue
                        url = "https://archive.org/download/" + ident + "/" + urllib.parse.quote(name, safe="")
                        proc = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", url, "-t", "3", "-f", "s16le", "-"], capture_output=True, timeout=20)
                        examples.append({"item": ident, "file": name, "license": rights, "decoded": proc.returncode == 0 and bool(proc.stdout)})
                        break
                except Exception as exc:
                    examples.append({"item": ident, "error": str(exc), "decoded": False})
                if len(examples) >= 2: break
            results["archive_samples"] = examples
        except Exception as exc:
            results["archive_search"] = {"valid": False, "error": str(exc)}
        try:
            proc = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", "https://stream.radioparadise.com/flac", "-t", "3", "-f", "s16le", "-"], capture_output=True, timeout=20)
            results["radio_paradise"] = {"decoded": proc.returncode == 0 and bool(proc.stdout), "error": proc.stderr.decode(errors="replace")[:300]}
        except Exception as exc:
            results["radio_paradise"] = {"decoded": False, "error": str(exc)}
    return results


def probe_v05():
    evidence = {}
    with tempfile.TemporaryDirectory() as tmp:
        path = pathlib.Path(tmp) / "data"
        for name, ident in (("Andy Lau", "f738bc44-5806-4013-aee4-5469c0c2ec30"),
                            ("Jacky Cheung", "a2cab261-63cc-4ccf-8023-6b6e8588bb62"),
                            ("Busi Mhlongo", "dc37528a-4dad-40c9-9cf2-e36ba326606d")):
            try:
                status = request("https://musicbrainz.org/ws/2/recording/?fmt=json&limit=50&artist=" + ident, path, follow=False)
                data = json.loads(path.read_bytes()) if status["http"] == 200 else {}
                evidence[name] = {"response": status, "recording_count": data.get("recording-count"), "page_count": len(data.get("recordings", [])), "metadata_only": True}
            except Exception as exc:
                evidence[name] = {"error": str(exc)}
            time.sleep(1.1)
        for genre in ("Pop", "Rock", "House", "Ambient", "Acoustic", "Devotional"):
            try:
                status = request(AUDIUS + "tracks/trending?limit=25&genre=" + urllib.parse.quote(genre), path, follow=False)
                data = json.loads(path.read_bytes()) if status["http"] == 200 else {}
                songs = [song for song in data.get("data", []) if song.get("genre", "").lower() == genre.lower()]
                eligible = list(candidates("Audius", {"data": songs}, genre))
                sample = {"response": status, "genre_matches": len(songs), "eligible": len(eligible), "decoded": False}
                if eligible:
                    title, audio, _ = eligible[0]
                    proc = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", audio, "-t", "3", "-f", "s16le", "-"], capture_output=True, timeout=20)
                    sample.update({"title": title, "decoded": proc.returncode == 0 and bool(proc.stdout)})
                evidence["genre_" + genre] = sample
            except Exception as exc:
                evidence["genre_" + genre] = {"error": str(exc), "decoded": False}
    return evidence


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="source-test.json")
    args = parser.parse_args()
    jobs = [(source, query) for source in ("Audius", "Wikimedia Commons", "Openverse")
            for query in ("piano", "Mozart", "春江花月夜", "钢琴", "isiZulu", "Maskandi", "刘德华", "张学友")]
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        observations = list(pool.map(lambda job: probe(*job), jobs))
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        charts = list(pool.map(probe_chart, ("cn", "za", "us")))
    pathlib.Path(args.out).write_text(json.dumps({
        "utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "scope": "Cloud runner only. Search responses and decoded audio samples. No Android or geographic validation.",
        "observations": observations,
        "added_sources": probe_added_sources(),
        "v05": probe_v05(),
        "chart_observations": charts,
        "warning": "Source eligibility probes are not the same as exact artist/language matching or Android playback.",
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
