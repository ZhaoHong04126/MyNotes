Offline Math Formula Recognition (Pix2Text MFR 1.5) models live in:
  app/src/main/assets/math_ocr/
    - encoder_model.onnx
    - decoder_model.onnx
    - tokenizer.json
    - generation_config.json
    - preprocessor_config.json
    - config.json

When these files are absent, Pix2TextOnnxMathRecognizer automatically falls back
to MockMathRecognizer so offline testing remains functional.
