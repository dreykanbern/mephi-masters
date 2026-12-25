import io
import os
import time
import unittest
from http.client import HTTPConnection
from pathlib import Path
from zipfile import ZipFile


def request(method, path, body=None):
    connection = HTTPConnection("127.0.0.1", int(os.environ["API_PORT"]), timeout=5)
    try:
        connection.request(method, path, body, {"Content-Type": "application/java-archive"})
        response = connection.getresponse()
        return response.status, response.read().decode().strip()
    finally:
        connection.close()


class JarCheckTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.archive = Path(os.environ["TEST_JAR"]).read_bytes()
        for _ in range(30):
            try:
                if request("GET", "/health") == (200, "OK"):
                    return
            except OSError:
                pass
            time.sleep(0.5)
        raise RuntimeError("API не запустился")

    def test_upload_executable_jar(self):
        self.assertEqual(
            request("POST", "/check", self.archive),
            (200, "Main-Class: ru.mephi.jarcheck.Main"),
        )

    def test_remove_declared_class_and_retry(self):
        incomplete = io.BytesIO()
        with ZipFile(io.BytesIO(self.archive)) as src, ZipFile(incomplete, "w") as dst:
            for name in src.namelist():
                if name != "ru/mephi/jarcheck/Main.class":
                    dst.writestr(name, src.read(name))
        self.assertEqual(
            request("POST", "/check", incomplete.getvalue()),
            (422, "Invalid JAR or missing main class"),
        )

    def test_reject_oversized_upload(self):
        self.assertEqual(request("POST", "/check", b"x" * (1024 * 1024 + 1))[0], 413)


if __name__ == "__main__":
    unittest.main(verbosity=2)
