import os
import stat
import tempfile
import unittest

from drsconnect_files import core
from drsconnect_files.core import FilesError

SAMPLE = """total 434
drwxrws--- 2 u0_a283  media_rw   3452 2026-02-24 03:32:13.911999951 -0600 Alarms
-rwxrwx--- 1 u0_a283 media_rw  1633353 2026-11-04 14:41:16.663544525 -0600 Report (final).pdf
-rw-rw---- 1 u0_a283                    ext_data_rw    0 2026-02-24 03:32:42.935999940 -0600 .nomedia
drwxrws--- 2 u0_a283 media_rw 3452 2026-02-24 03:32:13.955999951 -0600 Mis  fotos  ñandú
-rw-rw---- 1 u0_a1 media_rw 12 2026-02-24 03:32:13 -0600 -> raro -> nombre.txt
basura sin formato
"""


class Parse(unittest.TestCase):
    def test_parse(self):
        e = core.parse_ls(SAMPLE)
        self.assertEqual([x.name for x in e], [
            "Alarms", "Report (final).pdf", ".nomedia",
            "Mis  fotos  ñandú", "-> raro -> nombre.txt"])
        self.assertTrue(e[0].is_dir)
        self.assertFalse(e[1].is_dir)
        self.assertEqual(e[1].size, 1633353)
        self.assertEqual(e[1].mtime, "2026-11-04 14:41")

    def test_sort_dirs_first(self):
        names = [x.name for x in core.sort_entries(core.parse_ls(SAMPLE))]
        self.assertEqual(names[:2], ["Alarms", "Mis  fotos  ñandú"])

    def test_empty(self):
        self.assertEqual(core.parse_ls("total 0\n"), [])

    def test_human(self):
        self.assertEqual(core.human_size(500), "500 B")
        self.assertEqual(core.human_size(1536), "1.5 KB")


class Paths(unittest.TestCase):
    def test_ok(self):
        self.assertEqual(core.sanitize_remote_path("/sdcard/Download/../DCIM/"), "/sdcard/DCIM")
        self.assertEqual(core.sanitize_remote_path("DCIM"), "/sdcard/DCIM")
        self.assertEqual(core.sanitize_remote_path("/sdcard"), "/sdcard")

    def test_rejects(self):
        for bad in ["/data/data", "/sdcard/../data", "/sdcardx", "//etc", "", "/sdcard/a\nb", "/sdcard/\x00"]:
            with self.assertRaises(FilesError, msg=bad):
                core.sanitize_remote_path(bad)

    def test_custom_root(self):
        self.assertEqual(core.sanitize_remote_path("/storage/x/y", "/storage/x"), "/storage/x/y")
        with self.assertRaises(FilesError):
            core.sanitize_remote_path("/sdcard", "/storage/x")

    def test_quote(self):
        q = core.quote("/sdcard/it's $(rm -rf) a b;.txt")
        import shlex
        self.assertEqual(shlex.split(q), ["/sdcard/it's $(rm -rf) a b;.txt"])

    def test_name(self):
        self.assertEqual(core.validate_name(" ok "), "ok")
        for bad in ["", "..", "a/b", "x\ny"]:
            with self.assertRaises(FilesError):
                core.validate_name(bad)

    def test_parent(self):
        self.assertEqual(core.parent_of("/sdcard/a/b"), "/sdcard/a")
        self.assertEqual(core.parent_of("/sdcard"), "/sdcard")

    def test_uris(self):
        self.assertEqual(core.uris_to_paths("file:///tmp/a%20b.txt\r\n# c\r\nhttp://x\r\n"), ["/tmp/a b.txt"])

    def test_errors(self):
        self.assertIn("Permission", core.translate_error("rm: x: Permission denied"))
        self.assertIn("space", core.translate_error("No space left on device"))
        self.assertIn("not connected", core.translate_error("error: device offline"))


class Conf(unittest.TestCase):
    def test_parse(self):
        txt = "# comment\n\nDRSCONNECT_SERIAL = ABC123\nDRSCONNECT_WIFI=\"100.64.0.1:5555\"\n" \
              "EVIL=$(rm -rf /)\nDRSCONNECT_ADB='/opt/adb'\n  # indented\nnonsense\n"
        self.assertEqual(core.parse_conf(txt), {"DRSCONNECT_SERIAL": "ABC123",
                         "DRSCONNECT_WIFI": "100.64.0.1:5555", "DRSCONNECT_ADB": "/opt/adb"})

    def test_env_beats_file(self):
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "phone.conf")
            with open(p, "w") as f:
                f.write("DRSCONNECT_SERIAL=FROMFILE\nDRSCONNECT_WIFI=100.64.0.1:5555\n")
            cfg = core.load_config({"DRSCONNECT_SERIAL": "FROMENV"}, p)
            self.assertEqual(cfg["DRSCONNECT_SERIAL"], "FROMENV")
            self.assertEqual(cfg["DRSCONNECT_WIFI"], "100.64.0.1:5555")
            cfg = core.load_config({"DRSCONNECT_CAM_SERIAL": "ALIAS"}, p)
            self.assertNotIn("DRSCONNECT_SERIAL", cfg)
            self.assertEqual(core.load_config({}, os.path.join(d, "missing")), {})


def fake_adb(directory, lines):
    path = os.path.join(directory, "adb")
    body = "\n".join(lines)
    with open(path, "w") as f:
        f.write("#!/bin/sh\nif [ \"$1\" = devices ]; then\nprintf 'List of devices attached\\n%s' '" + body +
                "'\nfi\nexit 0\n")
    os.chmod(path, os.stat(path).st_mode | stat.S_IEXEC)
    return path


class Select(unittest.TestCase):
    def sel(self, lines, **kw):
        with tempfile.TemporaryDirectory() as d:
            adb = fake_adb(d, lines)
            return core.select_device(adb=adb, **kw)

    def test_single(self):
        self.assertEqual(self.sel(["ABC123\tdevice\n", "XYZ\tunauthorized\n"], serial="", wifi=""), "ABC123")

    def test_multiple_fails(self):
        with self.assertRaises(FilesError) as cm:
            self.sel(["ABC123\tdevice\n", "XYZ789\tdevice\n"], serial="", wifi="")
        self.assertIn("DRSCONNECT_SERIAL", str(cm.exception))

    def test_explicit(self):
        self.assertEqual(self.sel(["ABC123\tdevice\n", "XYZ789\tdevice\n"], serial="XYZ789", wifi=""), "XYZ789")

    def test_none(self):
        with self.assertRaises(FilesError):
            self.sel([], serial="", wifi="")

    def test_missing_serial(self):
        with self.assertRaises(FilesError):
            self.sel(["ABC123\tdevice\n"], serial="NOPE", wifi="")

    def test_wifi_fallback(self):
        self.assertEqual(self.sel(["100.64.0.1:5555\tdevice\n"], serial="ABC123", wifi="100.64.0.1:5555"),
                         "100.64.0.1:5555")


if __name__ == "__main__":
    unittest.main()
