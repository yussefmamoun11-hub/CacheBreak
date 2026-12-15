# CacheBreak Full Red Team Campaign — Final Safe Installer

This package targets only the isolated lab:

`C:\Users\user\CacheBreak-full-attack-lab`

It requires the existing branch `work/full-attack` and baseline commit beginning `1c84340`.

## Windows installation

Extract this ZIP to a new folder named `CacheBreak-Full-Campaign-FINAL` under Downloads. Open PowerShell in that extracted folder and run:

```powershell
py -3 .\Install-CacheBreak-Full-Campaign.py
```

Optional explicit path:

```powershell
py -3 .\Install-CacheBreak-Full-Campaign.py C:\Users\user\CacheBreak-full-attack-lab
```

The installer:
- allows only retained `tools/backups/` files from the previously rolled-back attempt;
- refuses any other pre-existing lab changes;
- backs up the dashboard before editing it;
- changes only `src/main/resources/static/index.html` and adds four files under `tools/`;
- validates JavaScript syntax with Node.js when available;
- runs `mvn clean verify` through `cmd.exe` on Windows (so `mvn.cmd` is executed correctly);
- requires at least 300 passing tests and zero failures/errors;
- restores the dashboard and removes files it added if any installation or test step fails.

It does not edit Java source/tests, Git metadata/history, or the original `CacheBreak-final-live` folder. No commit, push, merge, reset, or checkout is performed.

## Ubuntu / WSL install

After Windows installation succeeds, open Ubuntu 24.04:

```bash
cd /mnt/c/Users/user/Downloads/CacheBreak-Full-Campaign-FINAL/linux
chmod +x install-linux.sh
./install-linux.sh /mnt/c/Users/user/CacheBreak-full-attack-lab
source ~/.bashrc
```

If venv support is missing:

```bash
sudo apt update && sudo apt install -y python3-venv
```

## Run

Stop other CacheBreak instances using ports 8080–8082. Start only the isolated lab from Windows PowerShell:

```powershell
cd C:\Users\user\CacheBreak-full-attack-lab
mvn -q -DskipTests compile
java -cp target/classes com.cachebreak.Main
```

Then from Ubuntu:

```bash
cachebreak-attack
```

The client performs local preflight checks and sends four real local HTTP scenarios: Header/Vulnerable, Header/Secure, Query/Vulnerable, Query/Secure. It restores the original security mode after the run. Avoid other traffic against the lab while it runs because it requires unambiguous timeline correlation.

## Evidence and limitations

Full JSON and Markdown evidence reports are saved on the Ubuntu operator machine under `~/CacheBreak-Evidence/Campaigns`.

The existing Java `/api/attack/runs` endpoint retains only the latest 25 records in memory. The Campaign Center displays those backend records; local campaign reports persist independently. Request correlation uses one newly emitted cache decision per request/path, because the current TimelineEvent contract does not expose a dedicated request ID. The Java endpoint re-evaluates submitted measurements but does not independently capture raw request bodies at the Proxy. The report identifies client-measured evidence separately from backend-registered results.

An installer success is not a live demo success. Final project closure requires executing the campaign in Ubuntu and confirming the real records appear across the dashboard.
