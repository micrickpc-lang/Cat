"""Host-side Gecko privacy regression checks for the disposable Android audit build."""

import argparse
import json
import os
from pathlib import Path
import re
import socket
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


PACKAGE = "dev.cat.browser.audit"
RUNNER = f"{PACKAGE}.test/dev.cat.browser.PrivacyAuditInstrumentation"
FIXTURE = "https://example.net/"


class GeckoConnection:
    def __init__(self, port):
        self.socket = socket.create_connection(("127.0.0.1", port), timeout=10)
        self.reader = self.socket.makefile("rb")
        self.targets = {}
        try:
            if self.receive().get("applicationType") != "browser":
                raise RuntimeError("Unexpected Gecko debugger greeting")
        except BaseException:
            self.close()
            raise

    def close(self):
        self.reader.close()
        self.socket.close()

    def receive(self):
        header = bytearray()
        while (character := self.reader.read(1)) != b":":
            if not character:
                raise EOFError("Gecko closed its audit socket")
            header += character
        packet = json.loads(self.reader.read(int(header)))
        if packet.get("type") == "target-available-form":
            target = packet["target"]
            self.targets[target["browsingContextID"]] = target
        if packet.get("type") == "target-destroyed-form":
            actor = packet["target"]["actor"]
            self.targets = {context_id: target for context_id, target in self.targets.items()
                            if target["actor"] != actor}
        return packet

    def request(self, actor, method, **fields):
        packet = json.dumps({"to": actor, "type": method, **fields}).encode("utf-8")
        self.socket.sendall(str(len(packet)).encode("ascii") + b":" + packet)
        while True:
            response = self.receive()
            if response.get("from") == actor and not response.get("type"):
                if "error" in response:
                    raise RuntimeError(f"Gecko {method}: {response['error']}: {response.get('message')}")
                return response

    def evaluate(self, console, javascript):
        """Return the JSON-serializable value of an expression in its target realm."""
        text = f"""(async () => {{
            try {{ return JSON.stringify({{value: await ({javascript})}}); }}
            catch (error) {{ return JSON.stringify({{error: String(error)}}); }}
        }})()"""
        evaluation = self.request(console, "evaluateJSAsync", text=text, mapped={"await": True})["resultID"]
        while True:
            result = self.receive()
            if result.get("resultID") == evaluation:
                if result.get("exceptionMessage"):
                    raise RuntimeError(f"Gecko expression failed: {result['exceptionMessage']}")
                reply = json.loads(result["result"])
                if "error" in reply:
                    raise RuntimeError(f"Gecko expression failed: {reply['error']}")
                return reply["value"]

    def parent_console(self):
        descriptor = self.request("root", "getProcess", id=0)["processDescriptor"]
        return self.request(descriptor["actor"], "getTarget")["process"]["consoleActor"]

    def watch(self, tab):
        watcher = self.request(tab["actor"], "getWatcher", isServerTargetSwitchingEnabled=True)
        self.request(watcher["actor"], "watchTargets", targetType="frame")

    def navigate(self, tab, url):
        self.request(tab["actor"], "navigateTo", url=url, waitForLoad=False)

        def loaded_target():
            tabs = self.request("root", "listTabs")["tabs"]
            for candidate in tabs:
                if candidate["browserId"] == tab["browserId"]:
                    context_id = candidate["browsingContextID"]
                    target = self.targets.get(context_id)
                    if target and target.get("url") == url:
                        return candidate
            return None

        tab.update(wait_for(f"Gecko target at {url}", loaded_target))
        context_id = tab["browsingContextID"]
        self.evaluate_in(context_id, """(async () => {
            if (document.readyState === 'loading') {
                await new Promise(resolve => document.addEventListener('DOMContentLoaded', resolve, {once: true}));
            }
            return true;
        })()""")
        return context_id

    def evaluate_in(self, context_id, javascript):
        return self.evaluate(self.targets[context_id]["consoleActor"], javascript)


def adb_path():
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    return str(Path(sdk) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")) if sdk else "adb"


def wait_for(description, check, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if result := check():
            return result
        time.sleep(0.25)
    raise RuntimeError(f"Timed out waiting for {description}")


def require(condition, description):
    if not condition:
        raise AssertionError(description)
    print(f"PASS {description}", flush=True)


def site_state(gecko, context_id, value=None, clear=False):
    """Use only the synthetic Cat audit keys on the HTTPS example origin."""
    return gecko.evaluate_in(context_id, f"""(async () => {{
        const key = 'cat_privacy_audit_probe';
        const value = {json.dumps(value)};
        const clear = {json.dumps(clear)};
        const opening = indexedDB.open(key, 1);
        opening.onupgradeneeded = () => opening.result.createObjectStore('probe');
        const resultOf = request => new Promise((resolve, reject) => {{
            request.onsuccess = () => resolve(request.result);
            request.onerror = () => reject(request.error);
        }});
        const database = await resultOf(opening);
        try {{
            if (value !== null || clear) {{
                const attributes = '; Path=/; Secure; SameSite=None; Max-Age=';
                if (clear) {{
                    document.cookie = key + '=' + attributes + '0';
                    localStorage.removeItem(key);
                }} else {{
                    document.cookie = key + '=' + value + attributes + '300';
                    localStorage.setItem(key, value);
                }}
                const write = database.transaction('probe', 'readwrite');
                const committed = new Promise((resolve, reject) => {{
                    write.oncomplete = resolve;
                    write.onabort = () => reject(write.error);
                }});
                const store = write.objectStore('probe');
                if (clear) store.delete(key);
                else store.put(value, key);
                await committed;
            }}
            const cookie = document.cookie.split('; ').find(item => item.startsWith(key + '='));
            const stored = await resultOf(database.transaction('probe').objectStore('probe').get(key));
            return [cookie?.slice(key.length + 1) ?? null, localStorage.getItem(key), stored ?? null];
        }} finally {{
            database.close();
        }}
    }})()""")


def page_tree(gecko, console, context_id):
    return gecko.evaluate(console, f"""(() => {{
        const describe = context => {{
            const window = context.currentWindowGlobal;
            return {{ id: context.id, private: context.usePrivateBrowsing,
                storageContext: context.originAttributes.geckoViewSessionContextId,
                hasCurrentWindow: !!window,
                pid: window?.osPid, remoteType: window?.remoteType,
                url: window?.documentURI?.spec, children: context.children.map(describe) }};
        }};
        const context = BrowsingContext.get({context_id});
        return context ? describe(context) : null;
    }})()""")


def tab_closed(gecko, parent, tab):
    # A DevTools watcher can retain the BrowsingContext after Gecko destroys its window.
    context = page_tree(gecko, parent, tab["browsingContextID"])
    return (context is None or not context["hasCurrentWindow"]) and not any(
        candidate["browserId"] == tab["browserId"] for candidate in gecko.request("root", "listTabs")["tabs"])


def stored_origins(gecko, console, context_id):
    return gecko.evaluate(console, f"""(async () => {{
        const context = {json.dumps(context_id)};
        const pattern = JSON.stringify({{ privateBrowsingId: 1, geckoViewSessionContextId: context }});
        const cookies = Services.cookies.getCookiesWithOriginAttributes(pattern, 'example.net');
        const request = Services.qms.listCachedOrigins();
        const origins = await new Promise((resolve, reject) => {{
            request.callback = result => Components.isSuccessCode(result.resultCode)
                ? resolve(result.result) : reject(result.resultName);
        }});
        const count = origins.filter(origin =>
            ChromeUtils.createOriginAttributesFromOrigin(origin).geckoViewSessionContextId === context).length;
        return [cookies.length, count];
    }})()""")


def attach_frame(gecko, console, tab):
    top = tab["browsingContextID"]
    gecko.evaluate_in(top, f"""(() => {{
        const frame = document.createElement('iframe');
        frame.src = {json.dumps(FIXTURE)};
        document.body.append(frame);
        return true;
    }})()""")

    def frame_ready():
        tree = page_tree(gecko, console, top)
        return next((child for child in tree["children"] if child.get("url") == FIXTURE
                     and child["id"] in gecko.targets), None)

    return wait_for(f"HTTPS fixture frame under tab {top}", frame_ready)


def check_processes(gecko, parent, top, child, adb, location):
    browser_pid = gecko.evaluate(parent, "Services.appinfo.processID")
    require(len({top["pid"], child["pid"], browser_pid}) == 3 and
            all(item["pid"] > 0 and item["remoteType"].startswith("webIsolated=")
                for item in (top, child)), f"cross-site iframe uses a separate isolated Gecko process on {location}")
    users = {int(pid): user for user, pid in
             (line.split() for line in adb("shell", "ps", "-A", "-o", "USER,PID").splitlines()[1:])}
    require(all(re.fullmatch(r"u\d+_i\d+", users.get(item["pid"], "")) for item in (top, child)) and
            users[top["pid"]] != users[child["pid"]],
            f"Android assigns separate isolated UIDs on {location}")


def check_runtime(gecko, console):
    preferences = {
        "network.cookie.cookieBehavior.pbmode": 5,
        "privacy.fingerprintingProtection.pbmode": True,
        "privacy.resistFingerprinting": False,
        "privacy.resistFingerprinting.pbmode": False,
        "dom.security.https_only_mode": True,
        "dom.security.https_only_mode_send_http_background_request": False,
        "network.lna.blocking": True,
        "network.trr.mode": 5,
        "browser.safebrowsing.malware.enabled": True,
        "browser.safebrowsing.phishing.enabled": True,
        "browser.safebrowsing.realTime.enabled": False,
        "dom.storage_access.auto_grants": False,
        "privacy.restrict3rdpartystorage.heuristic.opened_window_after_interaction": False,
        "privacy.restrict3rdpartystorage.heuristic.navigation": False,
        "network.captive-portal-service.enabled": False,
        "network.connectivity-service.enabled": False,
        "datareporting.healthreport.uploadEnabled": False,
        "datareporting.usage.uploadEnabled": False,
        "toolkit.telemetry.unified": False,
        "browser.region.network.url": "",
        "dom.push.enabled": False,
        "dom.webnotifications.enabled": False,
    }
    names = json.dumps(list(preferences))
    live = gecko.evaluate(console, f"""Object.fromEntries({names}.map(name => {{
        const prefs = Services.prefs;
        const getter = {{ [prefs.PREF_BOOL]: 'getBoolPref', [prefs.PREF_INT]: 'getIntPref',
                          [prefs.PREF_STRING]: 'getStringPref' }}[prefs.getPrefType(name)];
        return [name, getter ? prefs[getter](name) : null];
    }}))""")
    mismatches = [name for name, value in preferences.items() if live[name] != value]
    require(not mismatches, f"live Gecko privacy preferences match policy ({len(preferences)} preferences)"
            if not mismatches else f"Gecko policy mismatch: {mismatches}")
    require(gecko.evaluate(console, "Services.prefs.getStringPref('urlclassifier.trackingTable')"
                           ".split(',').some(table => table.startsWith('content-track-'))"),
            "the live classifier includes the strict content tracking list")


def check_tracker_fixture(gecko, console):
    # Query the installed Gecko classifier locally. The fixture host is never contacted.
    def classified():
        return gecko.evaluate(console, """(async () => {
            const classifier = Cc['@mozilla.org/url-classifier/dbservice;1'].getService(Ci.nsIURIClassifier);
            const feature = classifier.getFeatureByName('tracking-protection');
            const uri = Services.io.newURI('https://itisatracker.org/');
            return await new Promise(resolve => classifier.asyncClassifyLocalWithFeatures(
                uri, [feature], Ci.nsIUrlClassifierFeature.blocklist,
                matches => resolve(matches.some(match => match.list.includes('moztest-track-simple')))
            ));
        })()""")

    wait_for("Gecko to classify Mozilla's synthetic tracker", classified, timeout=30)
    print("PASS Gecko classifies Mozilla's synthetic tracker from the loaded blocklist", flush=True)


def find_chrome(adb, label, prefer_clickable=False):
    filename = "/data/local/tmp/cat-tab-audit.xml"
    if filename not in adb("shell", "uiautomator", "dump", filename):
        return None
    try:
        tree = ET.fromstring(adb("shell", "cat", filename))
    finally:
        adb("shell", "rm", filename)
    matches = [node for node in tree.iter("node") if node.get("package") == PACKAGE and
               label in (node.get("content-desc"), node.get("text")) and node.get("enabled") == "true"]
    if prefer_clickable:
        return next((node for node in matches if node.get("clickable") == "true"), next(iter(matches), None))
    return next(iter(matches), None)


def tap_chrome(adb, label, long_press=False):
    # Element objects without children are falsey, so return the bounds instead.
    def bounds():
        node = find_chrome(adb, label, prefer_clickable=True)
        return node.get("bounds") if node is not None else None

    left, top, right, bottom = map(int, re.findall(r"\d+", wait_for(label, bounds)))
    point = str((left + right) // 2), str((top + bottom) // 2)
    if long_press:
        adb("shell", "input", "swipe", *point, *point, "700")
    else:
        adb("shell", "input", "tap", *point)


def gecko_tab_ids(gecko):
    return {tab["browserId"] for tab in gecko.request("root", "listTabs")["tabs"]}


def open_private_site(gecko, adb):
    previous = gecko_tab_ids(gecko)
    tap_chrome(adb, "HTTPS address")
    adb("shell", "input", "text", FIXTURE)
    tap_chrome(adb, "Open address")

    def loaded():
        return next((candidate for candidate in gecko.request("root", "listTabs")["tabs"]
                     if candidate["url"] == FIXTURE and candidate["browserId"] not in previous), None)

    tab = wait_for("a Gecko session started from the address bar", loaded)
    gecko.watch(tab)
    context = tab["browsingContextID"]

    def ready():
        if context not in gecko.targets:
            gecko.request("root", "listTabs")
        return context in gecko.targets and gecko.evaluate_in(
            context, "document.readyState !== 'loading' && location.protocol === 'https:'")

    wait_for("the new Gecko document", ready)
    return tab


def check_tabs(gecko, parent, first, adb):
    first_id = gecko.navigate(first, FIXTURE)
    first_context = page_tree(gecko, parent, first_id)["storageContext"]
    gecko.evaluate_in(first_id, "(document.title = 'Audit tab A', globalThis.catSwitchMarker = 1)")
    require(site_state(gecko, first_id, "tab-a") == ["tab-a"] * 3, "the first tab writes private site state")

    open_ids = gecko_tab_ids(gecko)
    tap_chrome(adb, "New tab")
    wait_for("the native blank tab", lambda: find_chrome(adb, "New tab search or address") is not None)
    require(gecko_tab_ids(gecko) == open_ids, "opening a blank tab creates no Gecko session")
    second = open_private_site(gecko, adb)
    second_id = second["browsingContextID"]
    second_context = page_tree(gecko, parent, second_id)["storageContext"]
    require(second_context and second_context != first_context, "private tabs use independent storage contexts")
    require(site_state(gecko, second_id) == [None] * 3, "a second tab cannot see the first tab's site state")
    gecko.evaluate_in(second_id, "(document.title = 'Audit tab B', globalThis.catSwitchMarker = 2)")
    require(site_state(gecko, second_id, "tab-b") == ["tab-b"] * 3, "the second tab writes its own state")

    for label, context, marker in (("Tab: Audit tab A", first_id, 1), ("Tab: Audit tab B", second_id, 2)):
        tap_chrome(adb, label)
        wait_for(label + " Gecko document to become visible", lambda: gecko.evaluate_in(
            context, f"document.visibilityState === 'visible' && globalThis.catSwitchMarker === {marker}"))
    print("PASS switching in the native tab strip preserves both loaded Gecko documents", flush=True)
    require(find_chrome(adb, "Verified HTTPS connection") is not None, "the native lock reflects Gecko's TLS state")

    def appearance():
        tap_chrome(adb, "Browser menu")
        tap_chrome(adb, "Settings")
        tap_chrome(adb, "Appearance")

    def back_from_appearance():
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        adb("shell", "input", "keyevent", "KEYCODE_BACK")

    def dark():
        return gecko.evaluate_in(second_id, "matchMedia('(prefers-color-scheme: dark)').matches")

    def languages():
        return gecko.evaluate_in(second_id, "[navigator.language, ...navigator.languages]")

    original_languages = languages()
    original_accept_language = gecko.evaluate(parent, "Services.prefs.getCharPref('intl.accept_languages')")
    appearance()
    tap_chrome(adb, "Dark")
    wait_for("the browser theme to update prefers-color-scheme", dark)
    tap_chrome(adb, "Always light")
    wait_for("the independent website light theme", lambda: not dark())
    tap_chrome(adb, "Always dark")
    wait_for("the independent website dark theme", dark)
    tap_chrome(adb, "Follow browser theme")
    tap_chrome(adb, "Русский")
    wait_for("the Russian settings title", lambda: find_chrome(adb, "Оформление") is not None)
    require(languages() == original_languages and
            gecko.evaluate(parent, "Services.prefs.getCharPref('intl.accept_languages')") == original_accept_language,
            "Russian UI leaves Gecko's language list and Accept-Language setting intact")
    tap_chrome(adb, "English")
    tap_chrome(adb, "Follow system")
    back_from_appearance()
    wait_for("the themed page to become visible", lambda: gecko.evaluate_in(
        second_id, "document.visibilityState === 'visible' && globalThis.catSwitchMarker === 2"))
    require(gecko.evaluate_in(first_id, "globalThis.catSwitchMarker === 1"),
            "changing color scheme and UI language preserves both Gecko documents")

    tap_chrome(adb, "Close tab: Audit tab A")
    wait_for("the first tab to close", lambda: tab_closed(gecko, parent, first))
    wait_for("the first tab's quota origins to clear", lambda: stored_origins(gecko, parent, first_context)[1] == 0)
    retained = stored_origins(gecko, parent, first_context)[0]
    print(f"PASS closed-tab quota origins are gone; Gecko private cookies during the live epoch: {retained}",
          flush=True)
    require(site_state(gecko, second_id) == ["tab-b"] * 3, "closing one tab leaves the other tab's state intact")

    tap_chrome(adb, "New tab")
    third = open_private_site(gecko, adb)
    third_id = third["browsingContextID"]
    gecko.evaluate_in(third_id, "(document.title = 'Audit tab C')")
    require(site_state(gecko, third_id) == [None] * 3, "a new tab cannot read retired or live tab state")
    tap_chrome(adb, "Tab: Audit tab B", long_press=True)
    tap_chrome(adb, "Close other tabs")
    wait_for("the neighboring tab to close", lambda: tab_closed(gecko, parent, third))
    wait_for("the retained tab to become visible", lambda: gecko.evaluate_in(
        second_id, "document.visibilityState === 'visible' && globalThis.catSwitchMarker === 2"))
    print("PASS long-press Close other tabs keeps the chosen document", flush=True)

    tap_chrome(adb, "New tab")
    tap_chrome(adb, "Browser menu")
    tap_chrome(adb, "Close all tabs")
    tap_chrome(adb, "Close all tabs")
    wait_for("the last old tab to close", lambda: tab_closed(gecko, parent, second))
    wait_for("a fresh start page", lambda: find_chrome(adb, "New tab search or address") is not None)
    require(find_chrome(adb, "Tab: Audit tab B") is None, "Close all tabs leaves only the new native tab")
    wait_for("both old contexts' site data to clear", lambda: all(
        stored_origins(gecko, parent, context) == [0, 0] for context in (first_context, second_context)))
    fresh = open_private_site(gecko, adb)
    require(site_state(gecko, fresh["browsingContextID"]) == [None] * 3,
            "closing the last old tab clears retired cookies and resets browsing state")
    return fresh


def check_clear_browsing_data(gecko, parent, fresh, regular_id, adb):
    private_id = fresh["browsingContextID"]
    private_context = page_tree(gecko, parent, private_id)["storageContext"]
    require(site_state(gecko, private_id, "clear-data") == ["clear-data"] * 3,
            "the clear-data test writes three private stores before clearing")
    tap_chrome(adb, "Browser menu")
    tap_chrome(adb, "Settings")
    tap_chrome(adb, "Privacy and security")
    tap_chrome(adb, "Clear browsing data")
    tap_chrome(adb, "Clear browsing data")
    wait_for("success from Gecko's clear-data API", lambda: find_chrome(adb, "Browsing data cleared.") is not None)
    wait_for("the cleared Gecko document to close", lambda: tab_closed(gecko, parent, fresh))
    print("PASS Clear browsing data closes the old private document", flush=True)
    wait_for("the cleared context's data to disappear", lambda: stored_origins(gecko, parent, private_context) == [0, 0])
    print("PASS Clear browsing data removes private cookies and quota-managed origins", flush=True)
    require(site_state(gecko, regular_id) == [None] * 3,
            "Clear browsing data also erases the independent regular audit control through Gecko's global API")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    wait_for("the fresh private tab", lambda: find_chrome(adb, "New tab search or address") is not None)
    require(len(gecko_tab_ids(gecko)) == 1, "Clear browsing data returns a fresh native private tab")


def run_checks(gecko, adb):
    parent = gecko.parent_console()
    check_runtime(gecko, parent)

    def find_regular():
        tabs = gecko.request("root", "listTabs")["tabs"]
        return next((tab for tab in tabs if tab["url"] == FIXTURE + "?cat-audit-regular"), None)

    regular = wait_for("the regular control", find_regular)
    gecko.watch(regular)
    require(gecko_tab_ids(gecko) == {regular["browserId"]}, "Cat starts with no private Gecko window")
    private = open_private_site(gecko, adb)

    regular_id = regular["browsingContextID"]
    private_id = private["browsingContextID"]
    require(not page_tree(gecko, parent, regular_id)["private"] and
            page_tree(gecko, parent, private_id)["private"], "Cat and the regular control use different private modes")
    storage_context = page_tree(gecko, parent, private_id)["storageContext"]
    require(bool(storage_context), "Cat uses a dedicated storage context")
    require(gecko.evaluate(parent, "Services.appinfo.fissionAutostart"), "Gecko reports Fission active")
    blank = [None, None, None]
    try:
        require(site_state(gecko, regular_id, "regular") == ["regular"] * 3,
                "the regular control can write synthetic site state")
        require(site_state(gecko, private_id) == blank, "regular state is hidden from the private session")
        require(site_state(gecko, private_id, "private") == ["private"] * 3,
                "first-party cookies, localStorage and IndexedDB work in private mode")
        require(gecko.evaluate_in(private_id,
                                  "[navigator.globalPrivacyControl, typeof RTCPeerConnection, isSecureContext, "
                                  "typeof PushManager, typeof Notification]")
                == [True, "undefined", True, "undefined", "undefined"],
                "private page exposes GPC and HTTPS with WebRTC, push and notifications unavailable")
        require(gecko.evaluate_in(private_id, "[4, 8].includes(navigator.hardwareConcurrency) && "
                                  "[0, 1, 5].includes(navigator.maxTouchPoints)"),
                "private page reports Mozilla's Android CPU and touch buckets")
        check_tracker_fixture(gecko, parent)

        frame_locations = ("https://example.com/", "https://example.org/")
        for index, location in enumerate(frame_locations):
            private_id = gecko.navigate(private, location)
            frame = attach_frame(gecko, parent, private)
            top = page_tree(gecko, parent, private_id)
            check_processes(gecko, parent, top, frame, adb, location)
            require(site_state(gecko, frame["id"]) == blank, f"unrelated site state is hidden on {location}")
            marker = f"partition-{index}"
            require(site_state(gecko, frame["id"], marker) == [marker] * 3,
                    f"embedded state is usable within its partition on {location}")

        gecko.navigate(private, frame_locations[0])
        frame = attach_frame(gecko, parent, private)
        require(site_state(gecko, frame["id"]) == ["partition-0"] * 3,
                "returning to the first top-level site restores only its own partition")
        private_id = gecko.navigate(private, FIXTURE)
        require(site_state(gecko, private_id) == ["private"] * 3,
                "partition writes leave first-party state unchanged during the session")
        counts = stored_origins(gecko, parent, storage_context)
        require(all(count >= 3 for count in counts),
                f"the cleanup probe sees all three stores before closure (cookies and quota origins: {counts})")

        adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{PACKAGE}/dev.cat.browser.MainActivity")
        wait_for("destruction of the previous Gecko browsing context",
                 lambda: tab_closed(gecko, parent, private))
        require(gecko_tab_ids(gecko) == {regular["browserId"]}, "reopening the activity restores no private Gecko session")
        wait_for("retired cookies and quota-managed origins to clear",
                 lambda: stored_origins(gecko, parent, storage_context) == [0, 0])
        require(True, "Gecko reports no cookies or quota-managed origins for the retired context")
        replacement = open_private_site(gecko, adb)
        replacement_id = replacement["browsingContextID"]
        require(replacement_id != private_id and page_tree(gecko, parent, replacement_id)["private"],
                "reopening Cat replaces its private context in the same Gecko runtime")
        require(page_tree(gecko, parent, replacement_id)["storageContext"] not in ("", storage_context),
                "the reopened session has a fresh storage context")
        require(site_state(gecko, replacement_id) == blank, "private first-party state is gone after closure")
        for location in frame_locations:
            gecko.navigate(replacement, location)
            frame = attach_frame(gecko, parent, replacement)
            require(site_state(gecko, frame["id"]) == blank, f"private partition state is gone on {location}")
        fresh = check_tabs(gecko, parent, replacement, adb)
        require(site_state(gecko, regular_id) == ["regular"] * 3,
                "private browsing and closure leave regular site state unchanged")
        check_clear_browsing_data(gecko, parent, fresh, regular_id, adb)
    finally:
        original_error = sys.exception()
        try:
            site_state(gecko, regular_id, clear=True)
        except (EOFError, KeyError, OSError, RuntimeError) as error:
            if original_error is None:
                raise
            original_error.add_note(f"The synthetic regular-control state could not be cleared: {error}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="ADB serial of the audit device")
    args = parser.parse_args()
    command = [adb_path(), "-s", args.serial]

    def adb(*arguments):
        return subprocess.check_output([*command, *arguments], encoding="utf-8", timeout=30).strip()

    adb("shell", "am", "force-stop", PACKAGE)
    port = int(adb("forward", "tcp:0", f"localabstract:{PACKAGE}/firefox-debugger-socket"))
    try:
        with subprocess.Popen([*command, "shell", "am", "instrument", "-w", RUNNER],
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as runner:
            try:
                def connect():
                    if runner.poll() is not None:
                        raise RuntimeError(f"Android audit instrumentation exited: {runner.stdout.read().strip()}")
                    try:
                        return GeckoConnection(port)
                    except (OSError, EOFError):
                        return None

                gecko = wait_for("the Gecko audit socket", connect, timeout=30)
                try:
                    run_checks(gecko, adb)
                finally:
                    gecko.close()
            finally:
                adb("shell", "am", "force-stop", PACKAGE)
    finally:
        adb("forward", "--remove", f"tcp:{port}")


if __name__ == "__main__":
    main()
