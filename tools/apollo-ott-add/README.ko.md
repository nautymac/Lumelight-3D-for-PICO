# Apollo OTT 등록 프로그램 (Apollo OTT Add)

[Apollo](https://github.com/ClassicOldSong/Apollo)나 Sunshine의 앱 목록에 OTT를 넣어 주는
작은 Windows 프로그램이다. 넣고 나면 Lumelight(또는 다른 Moonlight 앱)의 PC 앱 목록에
Netflix, YouTube 등이 따로 나온다.

이 프로그램이 없으면 Apollo 웹 화면에서 항목을 하나씩 만들고 명령을 직접 적어야 한다.

## 쓰는 법

1. 평소대로 Apollo(또는 Sunshine)를 설치하고 헤드셋과 연결(페어링)한다.
2. PC에서 `ApolloOttAddSetup.exe`를 실행해 **Install**을 누른다. 설치가 끝나면 프로그램이 바로 열리고, 그 뒤로는 시작 메뉴에 있다.
   Apollo의 설정이 `Program Files`에 있어서 관리자 권한을 묻는다.
3. 등록할 OTT에 표시하고 **적용**을 누른다. Apollo가 다시 시작되므로 보고 있던 화면은 끊긴다.
4. PC의 Edge에서 각 OTT에 한 번 로그인해 둔다.

이제 Lumelight의 PC 앱 목록에 OTT가 나온다. 누르면 Edge에서 전체 화면으로 열린다.
표시를 빼고 **적용**을 누르면 목록에서 빠진다.

- 직접 만든 항목은 이름이 같아도 바꾸지 않는다.
- 처음의 `apps.json`은 `apps.json.before-ott-add`로, 마지막으로 바꾸기 전의 것은 `apps.json.bak`으로 남는다.
- 목록에는 나오는데 실행이 안 되면 Apollo 웹 화면에서 그 기기에 앱 실행 권한을 준다.
- 영화가 검은 화면으로 나올 수 있다. Windows가 보호된 영상을 화면 캡처에서 빼기 때문이고, 이 프로그램은 그것을 바꾸지 않는다.

프로그램을 지우려면 설정 → 앱 → 설치된 앱 → Apollo OTT Add → 제거. 등록한 OTT는 Apollo 목록에 남으므로,
빼려면 먼저 표시를 빼고 **적용**을 누른다.

`ApolloOttAdd.exe`는 설치하지 않고 그대로 실행해도 된다.

## 만드는 파일

Apollo 설정 폴더(`C:\Program Files\Apollo\config`)에 만든다.

| 파일 | 내용 |
|---|---|
| `apps.json` | 표시한 OTT마다 항목 하나 |
| `ott-open.ps1` | OTT를 Edge 앱 창으로 열고 전체 화면으로 만든다 |
| `covers\ott-<이름>.png` | OTT 이름이 적힌 단순한 그림 |

## 빌드

```powershell
.\build.ps1
```

Windows에 들어 있는 C# 컴파일러를 쓰므로 빌드에도 실행에도 따로 설치할 것이 없다.
`build\ApolloOttAdd.exe`와, 그것을 안에 담은 설치 프로그램 `build\ApolloOttAddSetup.exe`가 나온다.
설치 프로그램은 영어이고, 프로그램 자체는 한국어 Windows에서는 한국어, 그 밖에는 영어로 나온다.

`ApolloOttAddSetup.exe /silent`는 창 없이 설치하고,
`"C:\Program Files\Apollo OTT Add\Uninstall.exe" /uninstall /silent`는 창 없이 지운다.

`ApolloOttAdd.exe --trial <폴더> netflix,youtube`는 그 폴더의 `apps.json`만 바꾸고 아무것도
다시 시작하지 않는다. 결과는 그 폴더의 `ott-add-trial.log`에 적힌다.
