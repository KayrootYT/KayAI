import json
import shutil
import subprocess
import tempfile
import unittest
import wave
import zipfile
from pathlib import Path

from stt_preprocess import prepare


class SttPreprocessTest(unittest.TestCase):
    def make_wav(self, path: Path, rate=16000, channels=1, seconds=1):
        with wave.open(str(path), "wb") as wav:
            wav.setnchannels(channels)
            wav.setsampwidth(2)
            wav.setframerate(rate)
            frame = (1000).to_bytes(2, "little", signed=True)
            wav.writeframes(frame * channels * rate * seconds)

    def make_archive(self, root: Path, source: Path, name: str):
        archive_path = root / "dataset.zip"
        with zipfile.ZipFile(archive_path, "w") as archive:
            archive.write(source, f"audio/{name}")
            archive.writestr("manifest.json", json.dumps({
                "samples": [{"file": f"audio/{name}", "transcript": "  hello   Kay  ", "language": "hinglish"}]
            }))
        return archive_path

    def test_converts_stereo_8khz_pcm16_to_mono_16khz(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav_path = root / "input.wav"
            self.make_wav(wav_path, rate=8000, channels=2)
            result = prepare(self.make_archive(root, wav_path, "source.wav"), root / "prepared")
            self.assertEqual(result["sampleCount"], 1)
            self.assertEqual(result["samples"][0]["transcript"], "hello Kay")
            self.assertEqual(result["samples"][0]["language"], "hinglish")
            with wave.open(str(root / "prepared/audio/000000.wav"), "rb") as prepared:
                self.assertEqual(prepared.getframerate(), 16000)
                self.assertEqual(prepared.getnchannels(), 1)
                self.assertEqual(prepared.getsampwidth(), 2)
                self.assertEqual(prepared.getnframes(), 16000)

    def test_mp3_and_mp4_audio_track_are_decoded_when_ffmpeg_available(self):
        ffmpeg = shutil.which("ffmpeg")
        if not ffmpeg:
            self.skipTest("FFmpeg not installed")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source.wav"
            self.make_wav(source)
            mp3 = root / "sample.mp3"
            subprocess.run([ffmpeg, "-y", "-v", "error", "-i", str(source), str(mp3)], check=True)
            mp4 = root / "sample.mp4"
            subprocess.run([
                ffmpeg, "-y", "-v", "error", "-f", "lavfi", "-i", "color=c=black:s=32x32:d=1",
                "-i", str(source), "-shortest", "-c:v", "mpeg4", "-c:a", "aac", str(mp4)
            ], check=True)
            for media in (mp3, mp4):
                result = prepare(self.make_archive(root, media, media.name), root / ("out_" + media.suffix[1:]))
                self.assertEqual(result["sampleCount"], 1)
                with wave.open(str(root / ("out_" + media.suffix[1:]) / "audio/000000.wav"), "rb") as output:
                    self.assertEqual(output.getframerate(), 16000)
                    self.assertEqual(output.getnchannels(), 1)

    def test_split_requires_speaker_ids(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav_path = root / "input.wav"
            self.make_wav(wav_path)
            archive_path = self.make_archive(root, wav_path, "source.wav")
            with self.assertRaisesRegex(ValueError, "speakerId"):
                prepare(archive_path, root / "out", make_split=True)

    def test_speaker_split_keeps_each_speaker_in_one_partition(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            wav_path = root / "input.wav"
            self.make_wav(wav_path)
            archive_path = root / "dataset.zip"
            samples = []
            with zipfile.ZipFile(archive_path, "w") as archive:
                for index, speaker in enumerate(("spk_a", "spk_b", "spk_c")):
                    name = f"audio/{index}.wav"
                    archive.write(wav_path, name)
                    samples.append({"file": name, "transcript": "hello", "speakerId": speaker})
                archive.writestr("manifest.json", json.dumps({"samples": samples}))
            result = prepare(archive_path, root / "prepared", make_split=True)
            self.assertEqual(set(result["speakerCounts"]), {"train", "validation", "test"})
            assignments = {}
            for sample in result["samples"]:
                previous = assignments.setdefault(sample["speakerId"], sample["split"])
                self.assertEqual(previous, sample["split"])
            self.assertEqual(set(assignments.values()), {"train", "validation", "test"})


if __name__ == "__main__":
    unittest.main()
