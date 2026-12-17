import json
import os
from pathlib import Path

import requests
from dotenv import load_dotenv


load_dotenv(Path(__file__).with_name(".env"))

api_key = os.getenv("YOUTUBE_API_KEY")

if not api_key:
    raise SystemExit("Nie znaleziono klucza API.")


video_id = input("Podaj ID filmu: ").strip()


url = "https://youtube.googleapis.com/youtube/v3/videos"


params = {
    "id": video_id,
    "part": "snippet,contentDetails,status"
}


headers = {
    "X-Goog-Api-Key": api_key
}


try:
    response = requests.get(
        url,
        params=params,
        headers=headers,
        timeout=15
    )

    data = response.json()

except requests.RequestException:
    raise SystemExit("Sprawdź połączenie z internetem.")


if not response.ok:
    error = data.get("error", {})

    raise SystemExit(
        f"HTTP {response.status_code}: {error.get('message')}"
    )


if not data.get("items"):
    raise SystemExit("Nie znaleziono dostępnego filmu.")


video = data["items"][0]

snippet = video["snippet"]

content_details = video["contentDetails"]

status = video["status"]


result = {
    "video_id": video["id"],
    "title": snippet["title"],
    "channel": snippet["channelTitle"],
    "thumbnail": snippet.get(
        "thumbnails", {}
    ).get("default", {}).get("url"),
    "duration_iso8601": content_details.get("duration"),
    "embeddable": status.get("embeddable")
}

print(json.dumps(result, indent=4, ensure_ascii=False))