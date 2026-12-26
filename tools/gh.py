#!/usr/bin/env python3
"""Small GitHub helper for the K&P app (run on the jumpbox).

  gh.py secrets            store the signing key + passwords as repo secrets
  gh.py runs [N]           show the last N build runs
  gh.py wait               wait for the newest run to finish, then show it
  gh.py fetch NAME DIR     download artifact NAME (app, screens, test-reports) of the newest run into DIR
  gh.py log                print the failed steps' log tail of the newest run

Reads the token from ~/.config/homelab-docs/github_kandp.env and the signing
details from kandp-signing.env. Never prints a secret value.
Needs: requests, pynacl.
"""
import base64, io, pathlib, sys, time, zipfile
import requests

CFG = pathlib.Path.home() / ".config/homelab-docs"
REPO = "oscarpv23/kandp-app"
API = f"https://api.github.com/repos/{REPO}"


def read_env(path):
    out = {}
    for line in path.read_text().splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            k, v = line.split("=", 1)
            out[k.strip()] = v.strip()
    return out


TOKEN = read_env(CFG / "github_kandp.env").get("GITHUB_TOKEN", "")
if not TOKEN:
    sys.exit("No token yet in ~/.config/homelab-docs/github_kandp.env")
S = requests.Session()
S.headers.update({"Authorization": f"Bearer {TOKEN}", "Accept": "application/vnd.github+json",
                  "X-GitHub-Api-Version": "2022-11-28", "User-Agent": "kandp-app-tools"})


def get(url, **kw):
    r = S.get(url if url.startswith("http") else API + url, timeout=30, **kw)
    r.raise_for_status()
    return r


def secrets():
    from nacl import encoding, public
    key = get("/actions/secrets/public-key").json()
    box = public.SealedBox(public.PublicKey(key["key"].encode(), encoding.Base64Encoder()))
    sign = read_env(CFG / "kandp-signing.env")
    values = {
        "KANDP_KEYSTORE_BASE64": base64.b64encode((CFG / sign["KEYSTORE_FILE"]).read_bytes()).decode(),
        "KANDP_KEYSTORE_PASSWORD": sign["KEYSTORE_PASSWORD"],
        "KANDP_KEY_ALIAS": sign["KEY_ALIAS"],
        "KANDP_KEY_PASSWORD": sign["KEY_PASSWORD"],
    }
    for name, value in values.items():
        enc = base64.b64encode(box.encrypt(value.encode())).decode()
        r = S.put(f"{API}/actions/secrets/{name}", json={"encrypted_value": enc, "key_id": key["key_id"]}, timeout=30)
        print(f"{name}: {'stored' if r.status_code in (201, 204) else 'FAILED ' + str(r.status_code)} (length {len(value)})")
    names = [s["name"] for s in get("/actions/secrets").json()["secrets"]]
    print("secrets on GitHub now:", ", ".join(sorted(names)))


def latest():
    return get("/actions/runs", params={"per_page": 1}).json()["workflow_runs"][0]


def show(run):
    print(f"#{run['run_number']} {run['head_sha'][:7]} {run['event']:<6} {run['status']:<11} {run['conclusion'] or '-':<9} {run['created_at']}  {run['display_title'][:60]}")


def runs(n=5):
    for run in get("/actions/runs", params={"per_page": n}).json()["workflow_runs"]:
        show(run)


def wait():
    run = latest()
    while run["status"] != "completed":
        time.sleep(20)
        run = get(f"/actions/runs/{run['id']}").json()
    show(run)
    for job in get(f"/actions/runs/{run['id']}/jobs").json()["jobs"]:
        for st in job["steps"]:
            if st["conclusion"] not in ("success", "skipped"):
                print(f"   step '{st['name']}': {st['conclusion']}")


def fetch(name, dest):
    run = latest()
    arts = get(f"/actions/runs/{run['id']}/artifacts").json()["artifacts"]
    art = next((a for a in arts if a["name"] == name), None)
    if not art:
        sys.exit(f"No artifact '{name}' in run #{run['run_number']} (have: {[a['name'] for a in arts]})")
    data = get(art["archive_download_url"]).content
    dest = pathlib.Path(dest)
    dest.mkdir(parents=True, exist_ok=True)
    zipfile.ZipFile(io.BytesIO(data)).extractall(dest)
    for p in sorted(dest.rglob("*")):
        if p.is_file():
            print(p, p.stat().st_size)


def log():
    run = latest()
    for job in get(f"/actions/runs/{run['id']}/jobs").json()["jobs"]:
        if job["conclusion"] == "failure":
            text = get(f"/actions/jobs/{job['id']}/logs").text
            lines = [l for l in text.splitlines()]
            errs = [l for l in lines if " e: " in l or "error:" in l.lower() or "FAILED" in l or "What went wrong" in l]
            print("\n".join(errs[-60:]) or "\n".join(lines[-80:]))


if __name__ == "__main__":
    cmd, *args = sys.argv[1:] or ["runs"]
    {"secrets": secrets, "runs": lambda *a: runs(int(a[0]) if a else 5), "wait": wait,
     "fetch": fetch, "log": log}[cmd](*args)
