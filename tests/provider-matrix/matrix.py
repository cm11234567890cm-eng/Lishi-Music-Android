"""Compare both real Catalog implementations. Decode samples in memory, never distribute audio."""
import argparse
import concurrent.futures
import json
import subprocess
import threading
import urllib.parse
from collections import defaultdict, deque
from pathlib import Path


def check(url):
    args = ["curl", "-fsSL", "--proto", "=https", "--proto-redir", "=https", "--max-time", "11",
            "--max-filesize", "4000000", "--range", "0-524287", "--user-agent",
            "GlobalMusicAndroid-audit/0.5.1 (https://github.com/cm11234567890cm-eng/Lishi-Music-Android)",
            "--write-out", "%{stderr}\n%{http_code} %{time_starttransfer}", url]
    sample = subprocess.run(args, capture_output=True)
    stamp = (sample.stderr.decode(errors="replace").strip().splitlines() or ["000 0"])[-1].split()
    code, first_byte = (int(stamp[0]), round(1000 * float(stamp[1]))) if len(stamp) == 2 else (0, 0)
    decoded = False
    reason = f"curl_exit_{sample.returncode}" if sample.returncode else "no_audio_bytes"
    if sample.returncode == 0 and sample.stdout:
        try:
            audio = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", "pipe:", "-map",
                                    "0:a:0", "-t", "0.25", "-f", "s16le", "pipe:"],
                                   input=sample.stdout, capture_output=True, timeout=4)
            decoded = audio.returncode == 0 and len(audio.stdout) > 0
            reason = "" if decoded else "ffmpeg_no_decodable_audio"
        except subprocess.TimeoutExpired:
            reason = "ffmpeg_timeout"
    return {"http": code, "first_byte_ms": first_byte, "audio_decoded": decoded, "failure": reason}


def external_probe(url):
    probe = subprocess.run(["curl", "-sSL", "--proto", "=https", "--proto-redir", "=https",
                            "--max-time", "12", "--max-filesize", "3000000", "--output", "/dev/null",
                            "--user-agent", "Mozilla/5.0", "--write-out", "%{http_code} %{url_effective}", url],
                           capture_output=True, text=True)
    code, _, final_url = probe.stdout.partition(" ")
    return {"url": url, "http": int(code or 0), "final_host": urllib.parse.urlparse(final_url).hostname,
            "curl_exit": probe.returncode}



def candidate_samples(full, spread):
    options = list(full.values())
    if not spread:
        return options[:6]
    priority = ["Wikimedia Commons", "Internet Archive", "ccMixter", "Openverse", "Audius"]
    order = {name: i for i, name in enumerate(priority)}
    buckets = defaultdict(deque)
    for item in options:
        choices = sorted(item, key=lambda hit: order.get(hit["source"], len(order)))
        buckets[choices[0]["source"]].append(choices)
    sources = sorted(buckets, key=lambda name: order.get(name, len(order)))
    return [buckets[name].popleft() for unused in range(4)
            for name in sources if buckets[name]]


def compare(records, probe, check_links=False, spread=False):
    grouped = defaultdict(list)
    for row in records:
        grouped[row["group"], row["query"]].append(row)
    def summarize(entry):
        (group, term), rows = entry
        full, external = defaultdict(list), {}
        for row in rows:
            for hit in row["rows"]:
                if hit["audio"].startswith("https://"):
                    full[hit["key"]].append(hit)
                elif hit["page"].startswith("https://"):
                    external.setdefault(hit["key"], hit)
        samples = []
        for options in candidate_samples(full, spread):
            for hit in options[:2]:
                evidence = probe(hit["audio"])
                samples.append({"title": hit["title"], "artist": hit["artist"], "source": hit["source"], **evidence})
                if evidence["audio_decoded"]:
                    break
            if sum(s["audio_decoded"] for s in samples) >= 3:
                break
        decoded = sum(s["audio_decoded"] for s in samples)
        checks = {}
        if check_links and group != "古典器乐":
            q = urllib.parse.quote(term)
            for name, url in {"Spotify": "https://open.spotify.com/search/" + q,
                              "YouTube Music": "https://music.youtube.com/search?q=" + q}.items():
                checks[name] = external_probe(url)
        return {"group": group, "query": term, "unique_full": len(full), "external": len(external),
                       "unique_results": len(full.keys() | external.keys()), "decoded": decoded, "samples": samples,
                       "provider_errors": {r["source"]: r["error"] for r in rows if "error" in r},
                "diagnostics": {row["source"]: {key: row[key] for key in ("providerRows", "strictMatchRejects",
                                  "archiveAudioCandidates", "archiveItemFetchErrors", "commercialRightsRejects") if key in row}
                                for row in rows},
                "external_http_probes": checks,
                "decode_failures": sum(not sample["audio_decoded"] for sample in samples),
                "passed": (len(full.keys() | external.keys()) >= 10 and decoded >= 3) if group == "古典器乐" else None}
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as queries:
        return list(queries.map(summarize, sorted(grouped.items())))


def by_provider(data, probe):
    grouped = defaultdict(dict)
    sources = defaultdict(set)
    for row in data["observations"]:
        if row["group"] != "古典器乐":
            continue
        provider = "Audius" if row["source"].startswith("AUDIUS") else row["source"]
        sources[provider].add(row["query"])
        candidates = grouped[provider, row["query"]]
        for hit in row["rows"]:
            if hit["audio"].startswith("https://"):
                candidates.setdefault(hit["key"], hit)

    def samples(entry):
        (provider, query), candidates = entry
        observed = []
        for key, hit in list(candidates.items())[:5]:
            observed.append({"key": key, "title": hit["title"], "artist": hit["artist"],
                             **probe(hit["audio"])})
        return {
            "provider": provider, "query": query, "candidate_count": len(candidates),
            "samples": observed
        }

    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        rows = list(pool.map(samples, sorted(grouped.items())))
    for provider, terms in sources.items():
        assert all(any(row["provider"] == provider and row["query"] == term for row in rows)
                   for term in terms)
    return rows


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    parser.add_argument("result", type=Path)
    parser.add_argument("--open-only", action="store_true")
    parser.add_argument("--spread", action="store_true")
    parser.add_argument("--full-audit", action="store_true")
    args = parser.parse_args()
    # Share identical public test probes, while retaining per-version results.
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        raw = [json.loads(path.read_text()) for path in (args.before, args.after)]
        futures = {}
        lock = threading.Lock()
        def probe(url):
            with lock:
                if url not in futures:
                    futures[url] = pool.submit(check, url)
                task = futures[url]
            return task.result()
        if args.open_only:
            for data in raw:
                data["observations"] = [row for row in data["observations"] if row["group"] == "古典器乐"]
        result = {data["variant"]: compare(data["observations"], probe, check_links=data["variant"] == "after",
                                           spread=args.spread) for data in raw}
        if args.full_audit:
            result["source_rotation"] = {
                data["variant"]: compare([row for row in data["observations"] if row["group"] == "古典器乐"],
                                         probe, spread=True)
                for data in raw
            }
            result["per_provider"] = {data["variant"]: by_provider(data, probe) for data in raw}
    args.result.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n")
    print("| 检索词 | 前 结果/解码 | 后 结果/解码 | 后 达标 |")
    print("| --- | ---: | ---: | --- |")
    for before, after in zip(result["before"], result["after"]):
        status = "仅外部" if after["passed"] is None else ("是" if after["passed"] else "否")
        print(f'| {after["query"]} | {before["unique_results"]}/{before["decoded"]} | '
              f'{after["unique_results"]}/{after["decoded"]} | {status} |')


if __name__ == "__main__":
    main()
