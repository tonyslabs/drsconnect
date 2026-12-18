import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
try:
    import backend as b
except ImportError as e:  # PySide6 no instalado: ver requirements.txt
    raise unittest.SkipTest(f"dependencias del panel de escritorio ausentes: {e}")


class T(unittest.TestCase):
    def test_route(self):
        self.assertEqual(b.route_label(None), "sin ruta")
        self.assertEqual(b.route_label({"online": True, "direct": True, "relay": "mia"}), "directo")
        self.assertEqual(b.route_label({"online": True, "direct": False, "relay": "mia"}), "relay mia")

    def test_age(self):
        self.assertEqual(b.human_age(100, now=130), "ahora")
        self.assertEqual(b.human_age(0, now=600), "10 min")
        self.assertEqual(b.human_age(0, now=7300), "2 h")
        self.assertEqual(b.human_age(0, now=200000), "2 d")

    def test_state_online_and_offline(self):
        peers = [{"host": "my-phone", "os": "android", "online": True, "direct": True, "relay": "mia"}]
        s = b.build_state({"devices": [{"name": "X", "online": True, "battery": 50}]}, peers, False, True, False)
        self.assertEqual(s["devices"][0]["route"], "directo")
        self.assertTrue(s["screen"])
        s = b.build_state({"devices": [{"name": "X", "online": False, "battery": 50}]}, peers, False, False, False)
        self.assertEqual(s["devices"][0]["battery"], -1)
        self.assertEqual(s["devices"][0]["route"], "sin conexión")
        self.assertEqual(b.build_state(None, [], False, False, False)["devices"], [])

    def test_state_matches_by_allowed_nodes(self):
        peers = [{"host": "a", "dns": "other-phone", "os": "iOS", "online": True, "direct": False, "relay": "nyc"},
                 {"host": "my-phone", "dns": "my-phone-2", "os": "android", "online": True, "direct": True, "relay": "mia"}]
        s = b.build_state({"devices": [{"name": "X", "online": True, "battery": 9}]}, peers, False, False, False, ["my-phone-2"])
        self.assertEqual(s["devices"][0]["route"], "directo")
        s = b.build_state({"devices": [{"name": "X", "online": True, "battery": 9}]}, peers, False, False, False, [])
        self.assertEqual(s["devices"][0]["route"], "sin ruta")  # ambiguo: dos teléfonos en línea

    def test_model(self):
        self.assertEqual(b.model_info("SM-G991U1")["title"], "Galaxy S21")
        self.assertEqual(b.model_info("Pixel 8")["brand"], "android")
        self.assertEqual(b.model_info("iPhone 11")["brand"], "apple")

    def test_send_file_decodes_file_url(self):
        from urllib.parse import unquote, urlparse
        self.assertEqual(unquote(urlparse("file:///tmp/mi%20foto%20%C3%B1.jpg").path), "/tmp/mi foto ñ.jpg")

    def test_friendly_error(self):
        self.assertIn("v4l2loopback", b.friendly_error("Error: drsconnect-camera device not found (is v4l2loopback loaded?)"))
        self.assertEqual(b.friendly_error("ERROR: no ADB device found"), "no hay móvil conectado por ADB")
        self.assertIn("ADB", b.friendly_error("Error: device ABC123XYZ is not connected or not authorized."))
        self.assertEqual(b.friendly_error("Error: algo raro"), "algo raro")
        self.assertEqual(b.friendly_error(""), "causa desconocida")

    def test_orientation(self):
        # trasera: teléfono en horizontal (giro 1) = imagen del sensor ya derecha; vertical (0) = 90° horarios
        self.assertEqual(b.needed_cw("back", 1), 0)
        self.assertEqual(b.needed_cw("back", 0), 90)
        self.assertEqual(b.needed_cw("front", 0), 270)   # medido en un Galaxy S21: frontal en vertical = 90° antihorarios
        self.assertEqual(b.needed_cw("front", 3), 180)
        self.assertEqual(b.preview_geometry(270), (180, 320, "transpose=2,hflip"))
        self.assertEqual(b.preview_geometry(0), (320, 180, "hflip"))
        self.assertEqual(b.preview_geometry(270, "front"), (180, 320, "transpose=2,hflip"))   # volteo tras girar (ambas cámaras)

    def test_preview_argv(self):
        a = b.preview_argv("/dev/video10", (1000, 40), 90)
        self.assertIn("-noborder", a); self.assertIn("nobuffer", a)
        self.assertEqual(a[a.index("-left") + 1], "820")          # pegada al borde derecho: 1000 - 180
        self.assertEqual(a[a.index("-vf") + 1], "transpose=1,hflip"); self.assertEqual(a[-1], "/dev/video10")
        self.assertEqual(b.preview_argv("/dev/video10", (1000, 40), 90)[b.preview_argv("/dev/video10", (1000, 40), 90).index("-vf") + 1], "transpose=1,hflip")

    def test_preview_fixed(self):
        a = b.preview_argv("/dev/video11", (1000, 40), 90, "front", fixed=True)
        self.assertEqual(a[a.index("-vf") + 1], "crop=ih*9/16:ih")
        self.assertNotIn("-vf", b.preview_argv("/dev/video11", (1000, 40), 0, "front", fixed=True))

    def test_fix_argv(self):
        a = b.fix_argv("/dev/video10", "/dev/video11", 270)
        vf = a[a.index("-vf") + 1]
        self.assertTrue(vf.startswith("transpose=2,hflip,scale=-2:720,pad=1280:720"))
        self.assertEqual(a[-1], "/dev/video11"); self.assertEqual(a[a.index("-i") + 1], "/dev/video10")
        self.assertTrue(b.fix_argv("/a", "/b", 0)[b.fix_argv("/a", "/b", 0).index("-vf") + 1].startswith("hflip,"))

    def test_cam_facing(self):
        import tempfile, os
        with tempfile.NamedTemporaryFile("w") as f:
            f.write(str(os.getpid()))
            f.flush()
            self.assertEqual(b.cam_facing(f.name), "back")   # este proceso no lleva --camera-facing
        self.assertEqual(b.cam_facing("/nonexistent"), "back")

    def test_recent_files(self):
        import tempfile, os
        with tempfile.TemporaryDirectory() as d:
            for i, n in enumerate(("a", "b", "c")):
                p = Path(d, n); p.write_text(n); os.utime(p, (i * 10 + 1000, i * 10 + 1000))
            self.assertEqual([f["name"] for f in b.recent_files(2, Path(d))], ["c", "b"])
        self.assertEqual(b.recent_files(2, Path("/nonexistent")), [])


if __name__ == "__main__":
    unittest.main()
