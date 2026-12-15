# 스냅텍스트 (SnapText)

카메라로 문서를 찍으면 기기 안에서 RapidOCR(ONNX)로 글자를 뽑아 바로 공유하거나 클립보드에 복사하는 안드로이드 앱.

## 테스트 빌드 설치

`main`에 푸시할 때마다 GitHub Actions가 APK를 만들어 **Releases → 최신 테스트 빌드(latest-debug)** 에 올립니다.
폰에서 GitHub에 로그인한 뒤 `snaptext-debug.apk`를 받아 설치하세요 (처음 한 번은 "출처를 알 수 없는 앱 설치" 허용 필요).

## 구조

- `app/src/main/java/com/snaptext/ocr/` — OCR 파이프라인 (검출 → 방향 분류 → 인식), DBNet 후처리는 순수 Kotlin
- `app/src/main/java/com/snaptext/ui/` — Compose + CameraX 화면
- `scripts/download_models.sh` — ONNX 모델 내려받기 (모델 파일은 저장소에 넣지 않음)

## 모델

RapidOCR 공식 모델 저장소에서 받습니다 (Apache-2.0):
- 검출: `ch_PP-OCRv5_det_mobile.onnx`
- 방향 분류: `ch_ppocr_mobile_v2.0_cls_mobile.onnx`
- 인식(한글+영문+숫자): `korean_PP-OCRv5_rec_mobile.onnx` (문자표는 모델 메타데이터에 포함)

## 로컬 빌드

```bash
./scripts/download_models.sh
./gradlew assembleDebug
```
`app/debug.keystore`는 테스트 빌드가 매번 덮어쓰기 설치되도록 넣어 둔 디버그 전용 키입니다. 출시용 서명 키는 따로 만듭니다.
