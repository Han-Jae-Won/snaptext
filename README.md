# 스냅텍스트 (SnapText)

카메라로 문서를 찍으면 기기 안에서 구글 ML Kit(오프라인 내장 모델)으로 글자를 뽑아 바로 공유하거나 클립보드에 복사하는 안드로이드 앱.

## 테스트 빌드 설치

`main`에 푸시할 때마다 GitHub Actions가 APK를 만들어 **Releases → 최신 테스트 빌드(latest-debug)** 에 올립니다.
폰에서 GitHub에 로그인한 뒤 `snaptext-debug.apk`를 받아 설치하세요 (처음 한 번은 "출처를 알 수 없는 앱 설치" 허용 필요).

## 구조

- `app/src/main/java/com/snaptext/ocr/` — ML Kit 인식(한글+영문 / 영문 전용)과 줄·문단 정리
- `app/src/main/java/com/snaptext/ui/` — Compose + CameraX 화면 (카메라, 결과, 기록, 설정)

처음에는 RapidOCR(ONNX)로 시작했지만, 실기기 비교에서 ML Kit 한글 인식이 더 정확해서 ML Kit 하나로 정리했습니다.

## 로컬 빌드

```bash
./gradlew assembleDebug
```
`app/debug.keystore`는 테스트 빌드가 매번 덮어쓰기 설치되도록 넣어 둔 디버그 전용 키입니다. 출시용 서명 키는 따로 만듭니다.
