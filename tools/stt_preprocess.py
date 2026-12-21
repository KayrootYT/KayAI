#!/usr/bin/env python3
"""Prepare KayAI's exported labeled STT ZIP for model training.

PCM16 WAV is handled natively. Other audio containers/codecs and videos are
decoded with FFmpeg (must be installed on the preprocessing host); video is
accepted only when it contains an audio stream. Output is always 16 kHz mono
PCM16 WAV. No transcript is generated or changed beyond whitespace cleanup.
"""
from __future__ import annotations

import argparse
import json
import math
import random
import shutil
import struct
import subprocess
import tempfile
import wave
import zipfile
from pathlib import Path


TARGET_RATE = 16_000
TARGET_CHANNELS = 1
MAX_DURATION_SECONDS = 15 * 60
MAX_DECODED_BYTES = TARGET_RATE * 2 * MAX_DURATION_SECONDS


def read_pcm16(path: Path) -> tuple[int, list[list[int]]]:
    with wave.open(str(path), "rb") as wav:
        channels = wav.getnchannels()
        rate = wav.getframerate()
        width = wav.getsampwidth()
        compression = wav.getcomptype()
        frames = wav.readframes(wav.getnframes())
    if width != 2 or compression != "NONE":
        raise ValueError(f"{path.name}: expected uncompressed PCM16 WAV")
    if channels < 1 or channels > 8 or rate < 8_000 or rate > 192_000:
        raise ValueError(f"{path.name}: unsupported channel count or sample rate")
    values = struct.unpack("<" + "h" * (len(frames) // 2), frames)
    return rate, [list(values[i:i + channels]) for i in range(0, len(values), channels)]


def decode_with_ffmpeg(source: Path, ffmpeg: str) -> list[float]:
    """Decode audio from any FFmpeg-supported container, including video."""
    command = [
        ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error",
        "-i", str(source), "-map", "0:a:0", "-vn", "-t", str(MAX_DURATION_SECONDS),
        "-ac", "1", "-ar", str(TARGET_RATE), "-f", "s16le", "pipe:1",
    ]
    try:
        completed = subprocess.run(
            command, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            check=False, timeout=180,
        )
    except subprocess.TimeoutExpired as exc:
        raise ValueError(f"{source.name}: FFmpeg decoding timed out") from exc
    if completed.returncode != 0:
        detail = completed.stderr.decode("utf-8", errors="replace").strip()[-1200:]
        raise ValueError(f"{source.name}: FFmpeg could not decode an audio stream. {detail}")
    raw = completed.stdout
    if len(raw) > MAX_DECODED_BYTES:
        raise ValueError(f"{source.name}: decoded audio exceeds the 15-minute limit")
    if len(raw) < TARGET_RATE * 2 // 10 or len(raw) % 2:
        raise ValueError(f"{source.name}: decoded audio is missing, too short, or invalid")
    values = struct.unpack("<" + "h" * (len(raw) // 2), raw)
    return [value / 32768.0 for value in values]


def load_audio(path: Path, ffmpeg: str | None) -> list[float]:
    # Keep the dependency-free path for standard PCM16 WAV.
    try:
        source_rate, frames = read_pcm16(path)
    except (wave.Error, EOFError, ValueError):
        if not ffmpeg:
            raise ValueError(
                f"{path.name}: not a supported PCM16 WAV. Install FFmpeg to decode "
                "MP3, M4A/AAC, FLAC, OGG, and video files."
            )
        return decode_with_ffmpeg(path, ffmpeg)
    mono = [sum(frame) / len(frame) / 32768.0 for frame in frames]
    return resample_linear(mono, source_rate, TARGET_RATE)


def resample_linear(samples: list[float], source_rate: int, target_rate: int) -> list[float]:
    if not samples:
        return []
    if source_rate == target_rate:
        return samples
    output_length = max(1, round(len(samples) * target_rate / source_rate))
    result: list[float] = []
    scale = source_rate / target_rate
    for index in range(output_length):
        position = index * scale
        left = min(int(position), len(samples) - 1)
        right = min(left + 1, len(samples) - 1)
        fraction = position - left
        result.append(samples[left] * (1.0 - fraction) + samples[right] * fraction)
    return result


def audio_quality(samples: list[float]) -> dict:
    if not samples:
        return {"peak": 0.0, "rms": 0.0, "silenceRatio": 1.0, "clippingRatio": 0.0}
    peak = max(abs(value) for value in samples)
    rms = math.sqrt(sum(value * value for value in samples) / len(samples))
    silence = sum(1 for value in samples if abs(value) < 0.005) / len(samples)
    clipping = sum(1 for value in samples if abs(value) >= 0.999) / len(samples)
    return {
        "peak": round(peak, 5),
        "rms": round(rms, 5),
        "silenceRatio": round(silence, 5),
        "clippingRatio": round(clipping, 5),
    }


def write_pcm16(path: Path, samples: list[float]) -> None:
    peak = max((abs(value) for value in samples), default=0.0)
    gain = min(0.95 / peak, 1.0) if peak > 0 else 1.0
    pcm = bytearray()
    for value in samples:
        scaled = max(-1.0, min(1.0, value * gain))
        integer = max(-32768, min(32767, round(scaled * 32767)))
        pcm.extend(struct.pack("<h", integer))
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(TARGET_CHANNELS)
        wav.setsampwidth(2)
        wav.setframerate(TARGET_RATE)
        wav.writeframes(pcm)


def prepare(archive_path: Path, output_dir: Path, make_split: bool = False,
            split_seed: int = 42, ffmpeg: str | None = None) -> dict:
    output_dir.mkdir(parents=True, exist_ok=True)
    ffmpeg = ffmpeg or shutil.which("ffmpeg")
    with zipfile.ZipFile(archive_path) as archive:
        try:
            manifest = json.loads(archive.read("manifest.json"))
        except (KeyError, json.JSONDecodeError) as exc:
            raise ValueError("Dataset ZIP must contain a valid manifest.json") from exc
        samples = manifest.get("samples")
        if not isinstance(samples, list) or not samples:
            raise ValueError("manifest.json has no labeled samples")

        prepared = []
        with tempfile.TemporaryDirectory(prefix="kayai-stt-") as temp_dir:
            temp_root = Path(temp_dir)
            for index, item in enumerate(samples):
                transcript = " ".join(str(item.get("transcript", "")).split())
                source_name = item.get("file", "")
                if not transcript or not isinstance(source_name, str) or not source_name.startswith("audio/"):
                    raise ValueError(f"Sample {index}: missing transcript or invalid audio path")
                try:
                    info = archive.getinfo(source_name)
                except KeyError as exc:
                    raise ValueError(f"Sample {index}: missing archive entry {source_name}") from exc
                if info.file_size <= 0 or info.file_size > 250 * 1024 * 1024:
                    raise ValueError(f"Sample {index}: source file is empty or exceeds 250 MB")
                # Use a private temporary directory; do not extract archive paths.
                suffix = Path(source_name).suffix[:12]
                temp = temp_root / f"sample_{index}{suffix}"
                temp.write_bytes(archive.read(source_name))
                normalized = load_audio(temp, ffmpeg)
                if len(normalized) < TARGET_RATE // 10:
                    raise ValueError(f"Sample {index}: audio is shorter than 100 ms")
                if len(normalized) > TARGET_RATE * MAX_DURATION_SECONDS:
                    raise ValueError(f"Sample {index}: audio exceeds the 15-minute limit")
                quality = audio_quality(normalized)
                if quality["rms"] < 0.0005:
                    raise ValueError(f"Sample {index}: audio is effectively silent; record it again.")
                output_name = f"audio/{index:06d}.wav"
                write_pcm16(output_dir / output_name, normalized)
                prepared.append({
                    "file": output_name,
                    "transcript": transcript,
                    "sampleRateHz": TARGET_RATE,
                    "channels": TARGET_CHANNELS,
                    "encoding": "pcm_s16le",
                    "durationSeconds": round(len(normalized) / TARGET_RATE, 3),
                    "speakerId": str(item.get("speakerId", "")).strip(),
                    "language": str(item.get("language", "other")).strip().lower(),
                    "quality": quality,
                })

    result = {
        "schemaVersion": 1,
        "dataset": "KayAI Hindi-English STT (prepared)",
        "audioProfile": "16000 Hz mono PCM16 little-endian",
        "sampleCount": len(prepared),
        "samples": prepared,
    }
    (output_dir / "manifest.prepared.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    if make_split:
        if any(not sample["speakerId"] for sample in prepared):
            raise ValueError(
                "Speaker-safe split requires speakerId on every manifest sample. "
                "Add speakerId values to manifest.json before using --split."
            )
        speakers = sorted({sample["speakerId"] for sample in prepared})
        random.Random(split_seed).shuffle(speakers)
        if len(speakers) < 3:
            raise ValueError("At least 3 distinct speakers are required for train/validation/test split.")
        train_cut = min(max(1, math.floor(len(speakers) * 0.8)), len(speakers) - 2)
        valid_cut = min(max(train_cut + 1, math.floor(len(speakers) * 0.9)), len(speakers) - 1)
        assignments = {}
        for speaker in speakers[:train_cut]:
            assignments[speaker] = "train"
        for speaker in speakers[train_cut:valid_cut]:
            assignments[speaker] = "validation"
        for speaker in speakers[valid_cut:]:
            assignments[speaker] = "test"
        for sample in prepared:
            sample["split"] = assignments[sample["speakerId"]]
        result["samples"] = prepared
        result["speakerCounts"] = {
            split: sum(1 for value in assignments.values() if value == split)
            for split in ("train", "validation", "test")
        }
        (output_dir / "manifest.prepared.json").write_text(
            json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )

    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset_zip", type=Path)
    parser.add_argument("output_dir", type=Path)
    parser.add_argument("--split", action="store_true", help="create speaker-isolated train/validation/test labels")
    parser.add_argument("--seed", type=int, default=42, help="deterministic speaker split seed (default: 42)")
    parser.add_argument("--ffmpeg", help="path to FFmpeg executable (auto-detected on PATH by default)")
    args = parser.parse_args()
    result = prepare(args.dataset_zip, args.output_dir, args.split, args.seed, args.ffmpeg)
    print(f"Prepared {result['sampleCount']} samples in {args.output_dir}")
    print("Audio: 16 kHz mono PCM16. WAV, audio-only containers, and video audio tracks are supported.")
    print("This is preprocessing, not model training.")


if __name__ == "__main__":
    main()
