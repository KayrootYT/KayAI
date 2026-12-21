# STT media import and preprocessing

The Voice Studio dataset ZIP intentionally preserves imported source media and its original file extension. The preprocessing stage converts each source into the model-training contract: **16 kHz, mono, PCM16 WAV**.

## Supported input

- PCM16 WAV: decoded by Python's standard `wave` module; no external decoder needed.
- MP3, M4A/AAC, FLAC, OGG and other FFmpeg-supported audio containers.
- Video containers such as MP4, MKV, WEBM and 3GP, provided they contain an audio stream. Video frames are discarded; only the first audio stream is used.

Non-WAV inputs require FFmpeg on the preprocessing host. Install it with `sudo apt-get install ffmpeg` on Ubuntu, or provide its executable with `--ffmpeg /path/to/ffmpeg`. The GitHub Actions preprocessing job installs FFmpeg and exercises MP3 and MP4 decoding.

## Safety and limits

- Source archive entries are written to a private temporary directory; archive paths are never extracted as filesystem paths.
- Each source archive entry is limited to 250 MB.
- Decoded output is capped at 15 minutes and FFmpeg has a 180-second timeout.
- Inputs without an audio stream, unsupported codecs, invalid or too-short output, and silent samples fail with an explicit error. They are not silently skipped.
- Transcript text remains user-provided ground truth; only whitespace is normalized.

## Run

```bash
sudo apt-get install ffmpeg
python tools/stt_preprocess.py dataset.zip prepared_dataset --split
```

The prepared manifest references normalized WAV files under `audio/`. This step prepares data; it does not train or fine-tune KayAI model weights.
