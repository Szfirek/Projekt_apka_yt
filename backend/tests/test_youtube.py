import unittest

from youtube import extract_youtube_id


class TestYouTubeId(unittest.TestCase):
    def test_valid_links(self):
        """Sprawdzenie poprawnych formatów adresów YouTube."""

        links = [
            "youtube.com/watch?v=t-ttQuXhhZU",
            "youtu.be/t-ttQuXhhZU",
            "m.youtube.com/watch?v=t-ttQuXhhZU",
            "http://m.youtube.com/watch/?t=30&v=t-ttQuXhhZU#t=45",
            "  HTTPS://WWW.YOUTUBE.COM/watch?v=t-ttQuXhhZU  ",
            "youtu.be/t-ttQuXhhZU/?t=90#fragment",
            "youtu.be/t-ttQuXhhZU?list=PLabc",
            "youtube.com/watch?v=t%2DttQuXhhZU",
            "youtu.be/t-ttQuXhhZU?si=abc123",
            "https://www.youtube.com/watch?t=30&v=t-ttQuXhhZU&list=PL123",
            "  https://YOUTU.BE/t-ttQuXhhZU/#t=20  ",
        ]

        for link in links:
            with self.subTest(link=link):
                self.assertEqual(extract_youtube_id(link), "t-ttQuXhhZU")

    def test_other_id(self):
        """Sprawdzenie innego identyfikatora filmu."""

        link = "https://youtu.be/Ab_12-cDe34"

        self.assertEqual(extract_youtube_id(link), "Ab_12-cDe34")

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
            "t-ttQuXhhZU",
            "youtube.com/watch?v=t-ttQuXhhZU&v",
            "youtube.com/watch?v=t-ttQuXhhZU&%76=t-ttQuXhhZU",
            "youtube.com/watch?v=&v=t-ttQuXhhZU",
            "youtube.com/watch#v=t-ttQuXhhZU",
            "youtube.com/watch?other=one%26v%3Dt-ttQuXhhZU",
            "youtube.com/watch?v=t%252DttQuXhhZU",
            "youtube.com/channel/t-ttQuXhhZU",
            "youtube.com/?v=t-ttQuXhhZU",
            "https://user@youtu.be/t-ttQuXhhZU",
            "https://youtu.be:443/t-ttQuXhhZU",
            "ftp://youtu.be/t-ttQuXhhZU",
            "youtu.be/t-ttQuXhhZU?si=%2",
            "youtu.be/t-ttQuXhhZU?si=a b",
            "youtu.be/t-ttQuXhhZU?si=a\nb",
            "youtube.com/watch?v=abcdefghiją",
        ]

        for link in links:
            with self.subTest(link=link):
                self.assertIsNone(extract_youtube_id(link))
