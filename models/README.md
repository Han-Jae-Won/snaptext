# 손글씨 인식 모델

앱이 손글씨 인식을 처음 켤 때 `main` 브랜치의 이 폴더에서 내려받아요(APK에는 들어가지 않아요). 이미 배포한 앱이 쓰는 파일이니 지우거나 바꾸지 말고, 새 모델은 새 이름으로 추가하세요. 저장소를 비공개로 바꾸면 앱에서 받을 수 없어요.

## handwriting-rec-2.onnx

- 바탕: [korean-handwriting-rec](https://huggingface.co/Rebeccaaaaaaaa/korean-handwriting-rec) (Apache-2.0). PaddleOCR PP-OCRv5 한국어 모델을 AI Hub 손글씨 데이터로 학습한 모델이에요.
- 바꾼 점: 공개 손글씨 글꼴(SIL OFL 1.1)로 만든 이미지로 글자 모양을 보는 부분(backbone)의 가중치만 추가 학습했어요. 구조, 글자 목록, 파일 크기는 바탕 모델과 같아요.
- 라이선스: Apache-2.0
- 오류율(띄어쓰기 제외): 실제 메모 4장 186자 10.8%(바탕 모델 12.4%), 또박또박 쓴 긴 글 1,580자 2.8%(바탕 모델 2.0%)
- SHA-256: `ba2fb742a580ff7698b5dfd214baed41c2d5c96b7871d966082dcabba4861182`
