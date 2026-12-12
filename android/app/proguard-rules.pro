# R8 규칙. 앱은 리플렉션·직렬화 라이브러리를 쓰지 않으므로(org.json 은 플랫폼 내장) 추가 규칙이 없다.
# 스택트레이스를 읽을 수 있게 줄 번호를 남긴다(Play Console 에 mapping.txt 업로드 권장).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
