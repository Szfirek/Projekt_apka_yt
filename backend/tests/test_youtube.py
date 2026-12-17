import unittest

from youtube import extract_youtube_id


class TestYouTubeId(unittest.TestCase):

    def test_valid_links(self):
        """Sprawdzenie poprawnych formatów adresów YouTube."""

        links = [
            "youtube.com/watch?v=t-ttQuXhhZU",
            "youtu.be/t-ttQuXhhZU",
            "m.youtube.com/watch?v=t-ttQuXhhZU",
            "youtu.be/t-ttQuXhhZU?si=abc123",
            "https://www.youtube.com/watch?t=30&v=t-ttQuXhhZU&list=PL123",
            "  https://YOUTU.BE/t-ttQuXhhZU/#t=20  ",
        ]

        for link in links:
            with self.subTest(link=link):
                self.assertEqual(
                    extract_youtube_id(link),
                    "t-ttQuXhhZU"
                )

    def test_other_id(self):
        """Sprawdzenie innego identyfikatora filmu."""

        link = "https://youtu.be/Ab_12-cDe34"

        self.assertEqual(
            extract_youtube_id(link),
            "Ab_12-cDe34"
        )

    def test_invalid_links(self):
        """Sprawdzenie niepoprawnych i nieobsługiwanych adresów."""

        links = [
            "",
            "youtube.com/watch",
            "youtube.com/watch?v=",
            "youtube.com/watch?v=t-ttQuXhhZU&v=Ab_12-cDe34",
            "youtu.be/abc",
            "youtu.be/t-ttQuXhhZUX",
            "youtu.be/t-ttQuXhhZ!",
            "youtu.be/t-ttQuXhhZU/extra",
            "youtube.com/playlist?list=PL123",
            "youtube.com.example.org/watch?v=t-ttQuXhhZU",
            "https://youtube.com@example.org/watch?v=t-ttQuXhhZU",
            "https://[bad",
        ]

        for link in links:
            with self.subTest(link=link):
                self.assertIsNone(extract_youtube_id(link))