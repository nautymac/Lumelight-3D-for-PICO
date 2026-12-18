<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="Lumelight 3D">
</p>

# Lumelight 3D for PICO

[English](README.md) · **한국어**

PC 화면을 PICO 헤드셋(PICO OS 6)으로 스트리밍해서 3D로 보는 앱입니다. Moonlight 기반이며
[Artemis](https://github.com/ClassicOldSong/moonlight-android)에서 갈라져 나왔습니다. 받은 영상을 눈마다 절반씩 보여
주는 화면에 바로 풉니다. 화면을 캡처하지 않습니다.

> **만드는 중입니다.** PICO 에뮬레이터 6.3.0에서 연결 직전까지만 시험했습니다. 헤드셋에서 실제 스트리밍은 아직
> 확인하지 않았습니다.

## 필요한 것

같은 네트워크에 [Sunshine](https://github.com/LizardByte/Sunshine)이나
[Apollo](https://github.com/ClassicOldSong/Apollo)가 설치된 PC.

## 3D

설정 › 3D 설정에서 고릅니다.

- **3D 소스 › 받은 그대로**: PC가 이미 3D를 보낼 때(입체로 만든 게임, 좌우 3D 영상). 좌우인지 상하인지는
  **스트림의 3D 배치**나 스트리밍 중 설정에서 고릅니다.
- **3D 소스 › 2D→3D**: 헤드셋이 평면 화면을 3D로 바꿉니다. 스트리밍 중에도 켜고 끌 수 있습니다.

## 스트리밍 중

PC 화면이 정면에 열립니다. **한 곳을 보고 꼬집으면 그 자리를 터치합니다.** 꼬집은 채 움직이면 태블릿처럼 넘어갑니다. 마우스용 프로그램을 쓸 때는 설정에서 꼬집기를 마우스로 바꿉니다.

**화면을 꼬집은 채 0.6초쯤 있으면** 화면 아래에 메뉴가 나옵니다. 화면을 짧게 꼬집거나 8초쯤 쓰지 않으면 사라집니다.

| | |
|---|---|
| 뒤로 | 열린 패널을 닫습니다. 없으면 스트림을 끝내고 앱 목록으로 갑니다. PC의 프로그램은 계속 실행됩니다 |
| 뒤로 감기 · 재생·멈춤 · 앞으로 감기 · 오프닝 건너뛰기 · 전체 화면 | 넷플릭스·유튜브의 단축키를 PC로 보냅니다(←, 스페이스, →, S, F). 영상 창이 PC에서 맨 앞에 있어야 합니다. 설정에서 숨길 수 있습니다 |
| 키보드 | 헤드셋 키보드로 PC에 입력합니다 |
| 오른쪽 클릭 | 다음 꼬집기를 오른쪽 클릭으로 바꿉니다 |
| PC 메뉴 | PC 세션 종료, 클립보드, 특수 키, 작업 관리자, 성능 표시 |
| 설정 | 2D→3D 변환과 깊이, 좌우 3D, 상하 3D, 평면. 3D에서 클릭할 기준, 화면 크기 |

메뉴가 열려 있는 동안 화면은 옆으로 비켜나고 클릭을 받지 않습니다. 화면을 꼬집으면 메뉴가 닫힙니다.

## Xbox 컨트롤러로

설정에서 **컨트롤러 › 마우스·리모컨으로 쓰기**를 켜거나 ≡(Start)를 길게 누릅니다. 끄면 다시 PC의 게임패드입니다.

| | |
|---|---|
| 왼쪽 스틱 | 포인터 |
| A / B | 클릭 / 오른쪽 클릭 |
| 오른쪽 스틱, 십자키 | 스크롤 |
| X | 재생·멈춤 |
| LB / RB | 10초 뒤로 / 앞으로 |
| Y | 전체 화면 |

## 넷플릭스·유튜브 등 OTT

Apollo는 자기 앱 목록에 있는 것만 보여 주고, OTT를 손으로 넣으려면 웹 화면에서 명령을 직접 적어야 합니다.
**Apollo OTT 등록 프로그램**(Apollo OTT Add)이 PC에서 그 일을 대신합니다. 실행해서 OTT에 표시하고 적용을 누르면,
여기 PC 앱 목록에 나오고 Edge에서 전체 화면으로 열립니다. 릴리스에 `ApolloOttAddSetup.exe`로 함께 들어갑니다.
소스와 자세한 설명은 [tools/apollo-ott-add](tools/apollo-ott-add/README.ko.md)에 있습니다.

## 말로 시키기

헤드셋의 비서에게 시킬 수 있게 등록되어 있습니다: PC 연결과 끊기, 3D 방식, 화면 크기, 키보드. 비서가 다른 회사 앱을
부르는지는 아직 확인하지 못했습니다.

## 설치

아직 릴리스가 없습니다. 릴리스에는 APK와 PC용 `ApolloOttAddSetup.exe`가 들어갑니다. 그때까지는 아래처럼 빌드한 뒤 `app/build/outputs/apk/nonRoot_gamePico/debug/`의 arm64 APK를
설치합니다. 패키지 이름은 `com.limelight.pico.noirdebug`입니다.

## 빌드

JDK 17, Android SDK와 NDK, `git submodule update --init --recursive`가 필요합니다. 경로에 공백이 없어야 합니다.

```
gradlew :app:assembleNonRoot_gamePicoDebug
```

## 알려진 한계

- 헤드셋의 2D→3D 변환 기능은 공개된 사용법이 없습니다. 헤드셋에 설치된 PICO 영상 플레이어 안의 기능을 불러
  쓰고, 실패하면 평면으로 보여 줍니다. 에뮬레이터에서는 스스로 거부하기 때문에 아직 확인하지 못했습니다.
- 꼬집기로는 왼쪽·오른쪽 클릭만 됩니다. 휠과 가운데 버튼은 없습니다.

내부 구조는 [docs/pico-headset-notes.md](docs/pico-headset-notes.md)(영문)에 있습니다.

## 관련 저장소

Leia 태블릿용 같은 앱: [Lumelight 3D](https://github.com/nautymac/Lumelight-3D). 이 저장소는 거기서 시작했고 그
빌드도 그대로 들어 있습니다.

## 라이선스

Moonlight, Artemis와 같은 GPL-3.0입니다. [LICENSE.txt](LICENSE.txt)를 보세요. 헤드셋 화면의 아이콘은 Material
Icons(Apache 2.0)입니다.
