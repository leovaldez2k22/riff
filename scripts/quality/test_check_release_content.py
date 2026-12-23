import unittest

import check_release_content as content

A = "http://schemas.android.com/apk/res/android:"


def manifest(application="", body="", permissions=None, package="com.musicglass.personal", extra=""):
    """An `aapt2 dump xmltree` of a manifest, as the tool prints it."""
    permissions = sorted(name.format(package=package) for name in content.PERMISSIONS) if permissions is None else permissions
    lines = ["N: android=http://schemas.android.com/apk/res/android (line=2)", "  E: manifest (line=2)",
             f'    A: package="{package}" (Raw: "{package}")', extra]
    for name in permissions:
        lines += ["      E: uses-permission (line=9)", f'        A: {A}name(0x01010003)="{name}" (Raw: "{name}")']
    lines += ["      E: application (line=20)", f"        A: {A}allowBackup(0x01010280)=false",
              f"        A: {A}usesCleartextTraffic(0x010104ec)=false", f"        A: {A}dataExtractionRules(0x0101063e)=@0x7f130000",
              application, component("activity", "com.musicglass.personal.MainActivity", "true"),
              component("service", "com.musicglass.personal.MusicPlaybackService", "true"),
              component("receiver", "androidx.media3.session.MediaButtonReceiver", "true"),
              component("activity", "androidx.media3.session.BluetoothValidationActivity", "true", "android.permission.BLUETOOTH_PRIVILEGED"),
              component("receiver", "androidx.profileinstaller.ProfileInstallReceiver", "true", "android.permission.DUMP"),
              component("service", "com.musicglass.personal.PlaybackTile", "true", "android.permission.BIND_QUICK_SETTINGS_TILE"),
              component("service", "com.musicglass.personal.SolverService", "false"), body]
    return content.parse_tree("\n".join(line for line in lines if line))


def component(kind, name, exported=None, permission=None, extra=""):
    lines = [f"          E: {kind} (line=30)", f'            A: {A}name(0x01010003)="{name}" (Raw: "{name}")']
    if permission:
        lines.append(f'            A: {A}permission(0x01010006)="{permission}" (Raw: "{permission}")')
    if exported is not None:
        lines.append(f"            A: {A}exported(0x01010010)={exported}")
    return "\n".join(lines + ([extra] if extra else []))


LAUNCHER = ("              E: intent-filter (line=41)\n                E: category (line=42)\n"
            f'                  A: {A}name(0x01010003)="android.intent.category.LAUNCHER" (Raw: "android.intent.category.LAUNCHER")')


def launcher_alias(name, enabled="false", permission=None, target="com.musicglass.personal.MainActivity"):
    """Feature 21: one of Riff+'s launcher entries, as aapt2 prints it."""
    extra = f'            A: {A}targetActivity(0x01010202)="{target}" (Raw: "{target}")\n            A: {A}enabled(0x0101000e)={enabled}\n' + LAUNCHER
    return component("activity-alias", name, "true", permission, extra=extra)


def plus_launchers(drop=None, enabled=content.LAUNCHER_DEFAULT):
    return "\n".join(launcher_alias(name, "true" if name == enabled else "false")
                     for name in sorted(content.LAUNCHER_ALIASES) if name != drop)


RULES = content.parse_tree("""E: data-extraction-rules (line=2)
    E: cloud-backup (line=3)
        E: exclude (line=4)
          A: domain="root" (Raw: "root")
          A: path="." (Raw: ".")
    E: device-transfer (line=6)
        E: exclude (line=7)
          A: domain="root" (Raw: "root")
          A: path="." (Raw: ".")""")


def failures(tree, rules=RULES, package="com.musicglass.personal"):
    return [text for ok, text in content.check_manifest(tree, package, rules) if not ok]


class ManifestChecks(unittest.TestCase):
    def test_the_reviewed_manifest_passes_every_check(self):
        self.assertEqual([], failures(manifest()))

    def test_attributes_are_read_with_and_without_a_resource_id(self):
        tree = manifest()
        self.assertEqual("com.musicglass.personal", tree.attributes["package"])
        self.assertEqual("false", tree.all("application")[0].get("allowBackup"))
        self.assertEqual("@0x7f130000", tree.all("application")[0].get("dataExtractionRules"))

    def test_backup_and_transfer_must_be_off_and_exclude_everything(self):
        self.assertTrue(any("backup disabled" in text for text in failures(content.parse_tree(
            "E: manifest (line=1)\n  A: package=\"com.musicglass.personal\" (Raw: \"x\")\n    E: application (line=2)\n"
            f"      A: {A}allowBackup(0x01010280)=true\n      A: {A}usesCleartextTraffic(0x010104ec)=false"))))
        self.assertTrue(any("exclude all app data" in text for text in failures(manifest(), rules=None)))
        partial = content.parse_tree("""E: data-extraction-rules (line=2)
    E: cloud-backup (line=3)
        E: exclude (line=4)
          A: domain="root" (Raw: "root")
          A: path="." (Raw: ".")""")
        self.assertTrue(any("exclude all app data" in text for text in failures(manifest(), rules=partial)))
        with_include = content.parse_tree("""E: data-extraction-rules (line=2)
    E: cloud-backup (line=3)
        E: include (line=4)
          A: domain="sharedpref" (Raw: "sharedpref")
        E: exclude (line=5)
          A: domain="root" (Raw: "root")
          A: path="." (Raw: ".")
    E: device-transfer (line=6)
        E: exclude (line=7)
          A: domain="root" (Raw: "root")
          A: path="." (Raw: ".")""")
        self.assertTrue(any("exclude all app data" in text for text in failures(manifest(), rules=with_include)))
        self.assertTrue(any("legacy backup" in text for text in failures(manifest(f"        A: {A}fullBackupContent(0x010104eb)=@0x7f130009"))))

    def test_cleartext_debuggable_test_only_and_shared_user_fail(self):
        self.assertTrue(any("network security" in text for text in failures(manifest(f"        A: {A}networkSecurityConfig(0x01010527)=@0x7f130002"))))
        self.assertTrue(any("not debuggable" in text for text in failures(manifest(f"        A: {A}debuggable(0x0101000f)=true"))))
        self.assertTrue(any("test-only" in text for text in failures(manifest(f"        A: {A}testOnly(0x01010272)=true"))))
        self.assertTrue(any("shared user" in text for text in failures(manifest(extra=f'    A: {A}sharedUserId(0x0101000b)="x.y" (Raw: "x.y")'))))
        shell = "          E: profileable (line=40)\n            A: " + A + "shell(0x01010594)=true"
        self.assertTrue(any("profileable" in text for text in failures(manifest(body=shell))))

    def test_only_the_full_edition_may_speak_plain_http_and_never_to_riffs_own_services(self):
        def config(hosts, base="true", subdomains="true", extra=""):
            names = "\n".join(f"        E: domain (line=5)\n          A: includeSubdomains={subdomains}\n          T: '{host}'" for host in sorted(hosts))
            return content.parse_tree("E: network-security-config (line=2)\n    E: base-config (line=3)\n      A: cleartextTrafficPermitted=" + base +
                                      "\n    E: domain-config (line=4)\n      A: cleartextTrafficPermitted=false\n" + names + extra)
        override = manifest(f"        A: {A}networkSecurityConfig(0x01010527)=@0x7f130002")

        def bad(tree, edition, network):
            return [text for ok, text in content.check_manifest(tree, "com.musicglass.personal", RULES, None, edition, network) if not ok and "network security" in text]
        self.assertEqual([], bad(override, "plus", config(content.HTTPS_ONLY)))
        self.assertEqual([], bad(manifest(), "riff", None))
        self.assertTrue(bad(override, "riff", config(content.HTTPS_ONLY)))
        self.assertTrue(bad(manifest(), "plus", None))
        self.assertTrue(bad(override, "plus", None))
        self.assertTrue(bad(override, "plus", config(content.HTTPS_ONLY - {"youtube.com"})))
        self.assertTrue(bad(override, "plus", config(content.HTTPS_ONLY | {"example.com"})))
        self.assertTrue(bad(override, "plus", config(content.HTTPS_ONLY, subdomains="false")))
        self.assertTrue(bad(override, "plus", config(content.HTTPS_ONLY, extra="\n    E: debug-overrides (line=9)")))

    def test_a_new_exported_component_or_a_lost_permission_guard_fails(self):
        self.assertTrue(any("reviewed six" in text for text in failures(manifest(body=component("activity", "com.musicglass.personal.ShareActivity", "true")))))
        unguarded = manifest()
        receiver = [item for item in unguarded.all("receiver") if item.get("name").endswith("ProfileInstallReceiver")][0]
        del receiver.attributes[A + "permission"]
        self.assertTrue(any("reviewed six" in text for text in failures(unguarded)))
        unexported = manifest()
        [item for item in unexported.all("service") if item.get("name").endswith("MusicPlaybackService")][0].attributes[A + "exported"] = "false"
        self.assertTrue(any("reviewed six" in text for text in failures(unexported)))
        self.assertFalse(any("launcher" in text for text in failures(manifest(body=plus_launchers()))))
        self.assertTrue(any("launcher entries" in text for text in failures(manifest(body=plus_launchers(drop=content.LAUNCHER_DEFAULT)))))
        guarded = plus_launchers(drop="com.musicglass.personal.LauncherDTeal") + "\n" + launcher_alias("com.musicglass.personal.LauncherDTeal", permission="x.Y")
        self.assertTrue(any("opens MainActivity unguarded" in text for text in failures(manifest(body=guarded))))
        elsewhere = plus_launchers(drop="com.musicglass.personal.LauncherCBlue") + "\n" + launcher_alias("com.musicglass.personal.LauncherCBlue", target="x.Other")
        self.assertTrue(any("opens MainActivity unguarded" in text for text in failures(manifest(body=elsewhere))))
        stranger = component("activity-alias", "com.musicglass.personal.Shortcut", "true")
        self.assertTrue(any("reviewed six" in text for text in failures(manifest(body=stranger))))
        implicit = component("receiver", "com.musicglass.personal.Boot", None, extra="              E: intent-filter (line=41)")
        self.assertTrue(any("exported is stated" in text for text in failures(manifest(body=implicit))))

    def test_providers_may_not_be_exported_or_grant_access(self):
        self.assertTrue(any("provider" in text for text in failures(manifest(body=component("provider", "x.Files", "true")))))
        granting = component("provider", "x.Files", "false", extra=f"            A: {A}grantUriPermissions(0x0101001b)=true")
        self.assertTrue(any("provider" in text for text in failures(manifest(body=granting))))
        self.assertEqual([], failures(manifest(body=component("provider", "androidx.startup.InitializationProvider", "false"))))

    # Q18-043: the lyric card's share provider is the one that may grant access, and only as reviewed.
    @staticmethod
    def share(name="androidx.core.content.FileProvider", authority="com.musicglass.personal.files", exported="false"):
        extra = "\n".join([f"            A: {A}authorities(0x01010018)=\"{authority}\" (Raw: \"{authority}\")",
                           f"            A: {A}grantUriPermissions(0x0101001b)=true",
                           "            E: meta-data (line=40)",
                           f"              A: {A}name(0x01010003)=\"android.support.FILE_PROVIDER_PATHS\" (Raw: \"android.support.FILE_PROVIDER_PATHS\")",
                           f"              A: {A}resource(0x01010025)=@0x7f150004"])
        return component("provider", name, exported, extra=extra)

    @staticmethod
    def paths(*entries):
        lines = ["E: paths (line=3)"]
        for kind, name, path in entries:
            lines += [f"  E: {kind} (line=4)", f'    A: name="{name}" (Raw: "{name}")', f'    A: path="{path}" (Raw: "{path}")']
        return content.parse_tree("\n".join(lines))

    def provider_failures(self, body, paths):
        return [text for ok, text in content.check_manifest(manifest(body=body), "com.musicglass.personal", RULES, paths) if not ok]

    def test_the_reviewed_share_provider_passes(self):
        reviewed = self.paths(("cache-path", "shared_lyrics", "shared_lyrics/"))
        self.assertEqual([], self.provider_failures(self.share(), reviewed))
        ok = [text for good, text in content.check_manifest(manifest(body=self.share()), "com.musicglass.personal", RULES, reviewed) if good]
        self.assertTrue(any("reviewed: cache/shared_lyrics only" in text for text in ok))

    def test_a_wider_or_different_share_fails(self):
        reviewed = self.paths(("cache-path", "shared_lyrics", "shared_lyrics/"))
        for paths in (self.paths(("cache-path", "shared_lyrics", ".")), self.paths(("files-path", "shared_lyrics", "shared_lyrics/")),
                      self.paths(("cache-path", "shared_lyrics", "shared_lyrics/"), ("root-path", "all", "/")), None):
            self.assertTrue(any("share provider" in text for text in self.provider_failures(self.share(), paths)), paths)
        self.assertTrue(any("share provider" in text for text in self.provider_failures(self.share(authority="x.files"), reviewed)))
        self.assertTrue(any("share provider" in text for text in self.provider_failures(self.share(name="x.MyProvider"), reviewed)))
        self.assertTrue(any("exported" in text for text in self.provider_failures(self.share(exported="true"), reviewed)))
        two = self.share() + "\n" + component("provider", "x.Other", "false", extra=f"            A: {A}grantUriPermissions(0x0101001b)=true")
        self.assertTrue(any("share provider" in text for text in self.provider_failures(two, reviewed)))

    def test_permissions_must_be_exactly_the_reviewed_list(self):
        wanted = sorted(name.format(package="com.musicglass.personal") for name in content.PERMISSIONS)
        self.assertTrue(any("added ['android.permission.READ_CONTACTS']" in text for text in failures(manifest(permissions=wanted + ["android.permission.READ_CONTACTS"]))))
        self.assertTrue(any("missing" in text for text in failures(manifest(permissions=wanted[1:]))))

    def test_test_stress_and_benchmark_entries_fail(self):
        for name in ("com.musicglass.personal.FeatureTestActivity", "com.musicglass.personal.StressDiagnostics", "com.musicglass.personal.BenchmarkFeed"):
            self.assertTrue(any("entry in the manifest" in text for text in failures(manifest(body=component("activity", name, "false")))), name)
        self.assertTrue(any("instrumentation" in text for text in failures(manifest(body="      E: instrumentation (line=50)"))))

    def test_the_package_must_match(self):
        self.assertTrue(any("package is" in text for text in failures(manifest(package="com.musicglass.personal.benchmark"))))


class FileChecks(unittest.TestCase):
    def failed(self, names, dex=()):
        return [text for ok, text in content.check_files(names, list(dex)) if not ok]

    def test_a_plain_release_passes_and_the_build_identity_file_is_allowed(self):
        self.assertEqual([], self.failed(["classes.dex", "assets/quality/build-identity.json", "assets/dexopt/baseline.prof", "res/4j.xml"], [b"Lcom/musicglass/personal/MainActivity;"]))

    def test_fixture_and_benchmark_files_and_classes_fail(self):
        self.assertTrue(self.failed(["assets/quality/audio/tone-a.wav"]))
        self.assertTrue(self.failed(["assets/quality/provider/home.json"]))
        self.assertTrue(self.failed(["assets/home.json"]))
        self.assertTrue(self.failed(["res/xml/fixture_network_security_config.xml"]))
        for mark in content.FOREIGN_DEX:
            self.assertTrue(self.failed(["classes.dex"], [b"\x00" + mark + b"\x00"]), mark)

    def test_key_and_credential_files_fail(self):
        for name in ("riff-release.jks", "assets/debug.keystore", "release-signing.properties", "META-INF/x.p12", "assets/.env", "assets/.env.local",
                     "local.properties", "assets/google-services.json", "assets/id_rsa", "server.pem", "private.key"):
            self.assertTrue(self.failed([name]), name)
        self.assertEqual([], self.failed(["assets/environment.json", "kotlin/kotlin.kotlin_builtins", "META-INF/androidx.core_core.version"]))


class CertificateChecks(unittest.TestCase):
    PIN = "ac" * 32

    def test_an_unsigned_apk_is_not_a_pass(self):
        ok, text = content.check_certificate("", False, self.PIN)
        self.assertIsNone(ok)
        self.assertIn("not checked", text)
        self.assertFalse(content.is_signed(["META-INF/MANIFEST.MF", "classes.dex"]))
        self.assertTrue(content.is_signed(["META-INF/RIFF.RSA"]))

    def test_the_pinned_certificate_passes_and_any_other_fails(self):
        line = "Signer #1 certificate SHA-256 digest: "
        self.assertEqual(True, content.check_certificate(line + self.PIN, True, self.PIN)[0])
        self.assertEqual(True, content.check_certificate(line + self.PIN.upper(), True, self.PIN)[0])
        self.assertEqual(False, content.check_certificate(line + "bd" * 32, True, self.PIN)[0])
        self.assertEqual(False, content.check_certificate("", True, self.PIN)[0])
        two = line + self.PIN + "\nSigner #2 certificate SHA-256 digest: " + "bd" * 32
        self.assertEqual(False, content.check_certificate(two, True, self.PIN)[0])

    # Q18-047: a v2-only signature leaves no META-INF signature file; apksigner decides when it is given.
    def test_apksigner_decides_whether_an_apk_is_signed(self):
        line = "Signer #1 certificate SHA-256 digest: " + self.PIN
        self.assertEqual((True, None), content.signature_state(False, True, line))
        self.assertEqual((True, None), content.signature_state(True, True, line))
        self.assertEqual((False, None), content.signature_state(False, False, "DOES NOT VERIFY\nERROR: Missing META-INF/MANIFEST.MF"))
        signed, problem = content.signature_state(True, False, "DOES NOT VERIFY")
        self.assertTrue(signed); self.assertIn("does not verify", problem)
        self.assertEqual((False, None), content.signature_state(False, None, ""))
        self.assertEqual((True, "apksigner is given for a signed APK"), content.signature_state(True, None, ""))

    def test_a_v2_signed_apk_with_another_key_fails(self):
        signed, problem = content.signature_state(False, True, "Signer #1 certificate SHA-256 digest: " + "bd" * 32)
        self.assertTrue(signed); self.assertIsNone(problem)
        self.assertEqual(False, content.check_certificate("Signer #1 certificate SHA-256 digest: " + "bd" * 32, signed, self.PIN)[0])

    def test_the_pin_is_read_from_the_signing_document(self):
        self.assertEqual(self.PIN, content.pinned_certificate("text\nCertificate SHA-256: " + self.PIN + "\nmore"))
        with self.assertRaises(content.ContentError):
            content.pinned_certificate("no pin here")


class Parsing(unittest.TestCase):
    def test_a_resource_reference_is_resolved_to_its_file(self):
        dump = "    resource 0x7f130000 xml/data_extraction_rules\n      () (file) res/4j.xml type=XML\n    resource 0x7f130001 xml/other\n      () (file) res/VZ.xml type=XML\n"
        self.assertEqual("res/4j.xml", content.resource_file(dump, "@0x7f130000"))
        with self.assertRaises(content.ContentError):
            content.resource_file(dump, "@0x7f139999")

    def test_an_empty_or_broken_dump_is_an_error_not_a_pass(self):
        with self.assertRaises(content.ContentError):
            content.parse_tree("")
        with self.assertRaises(content.ContentError):
            content.parse_tree("E: manifest (line=1)\n  A: nonsense")


if __name__ == "__main__":
    unittest.main()
