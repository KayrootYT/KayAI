import json
import tempfile
import unittest
import wave
import zipfile
from pathlib import Path

from stt_preprocess import prepare


class SttPreprocessTest(unittest.TestCase):
    def test_converts_stereo_8khz_pcm16_to_mono_16khz(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav_path = root / "input.wav"
            with wave.open(str(wav_path), "wb") as wav:
                wav.setnchannels(2)
                wav.setsampwidth(2)
                wav.setframerate(8000)
                wav.writeframes(b"".join((1000).to_bytes(2, "little", signed=True) * 2 for _ in range(8000)))
            archive_path = root / "dataset.zip"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.write(wav_path, "audio/source.wav")
                archive.writestr("manifest.json", json.dumps({
                    "samples": [{"file": "audio/source.wav", "transcript": "  hello   Kay  "}]
                }))
            output = root / "prepared"
            result = prepare(archive_path, output)
            self.assertEqual(result["sampleCount"], 1)
            self.assertEqual(result["samples"][0]["transcript"], "hello Kay")
            with wave.open(str(output / "audio/000000.wav"), "rb") as prepared:
                self.assertEqual(prepared.getframerate(), 16000)
                self.assertEqual(prepared.getnchannels(), 1)
                self.assertEqual(prepared.getsampwidth(), 2)
                self.assertEqual(prepared.getnframes(), 16000)

    def test_split_requires_speaker_ids(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav_path = root / "input.wav"
            with wave.open(str(wav_path), "wb") as wav:
                wav.setnchannels(1)
                wav.setsampwidth(2)
                wav.setframerate(16000)
                wav.writeframes(b"\x00\x00" * 1600)
            archive_path = root / "dataset.zip"
            with zipfile.ZipFile(archive_path, "w") as archive:
                archive.write(wav_path, "audio/source.wav")
                archive.writestr("manifest.json", json.dumps({
                    "samples": [{"file": "audio/source.wav", "transcript": "test"}]
                }))
            with self.assertRaisesRegex(ValueError, "speakerId"):
                prepare(archive_path, root / "out", make_split=True)


if __name__ == "__main__":
    unittest.main()
