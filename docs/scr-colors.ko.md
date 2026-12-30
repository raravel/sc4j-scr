# scr_colors.py v4 호환 모드

포크의 `eud` 브랜치에서 `.\gradlew.bat :jar`를 실행하면 `build/libs/scr.jar`가 생성됩니다. 이 모드와 같은 버전의 SC4J 0.3.0 엔진을 사용합니다.

PowerShell에서 아래 명령을 실행합니다. `$engine`은 SC4J 엔진 폴더이고 `$map`은 원본 플러그인을 넣어 빌드한 맵입니다.

```powershell
$engine = "$env:LOCALAPPDATA\eud-agent\maptest\sc4j-0.3.0+scr-v0.3.0-eud.1\engine"
$map = "$PWD\build\SC4J-Colors-Probe.scx"
& "$engine\java\bin\java.exe" "-Dsc4j.scr.colors32=true" "-Djava.library.path=$engine\runtime\lib\natives" -cp "$engine\runtime\lib\*" org.fogofwarlabs.sc4j.runtime.RuntimeMain --install "$PWD\build" --mod "$PWD\build\libs\scr.jar" --no-port-mapping -- --data "C:\Program Files (x86)\StarCraft" --locale koKR --renderer hd --ums "$map"
```

`--renderer sd`로 바꾸면 SD 화면을 비교할 수 있습니다. `-Dsc4j.scr.colors32=true`를 빼면 기본 64비트 와이어프레임으로 돌아갑니다. 별도로 설치된 모드 파일을 교체할 필요가 없습니다.

## 동작 범위

32비트 모드는 원본 GRP 프레임 표를 노출합니다. 이때 플러그인의 `Is64BitWireframe()` 검사가 32비트 분기로 들어갑니다. 색상 표와 초기화·복구 주소에 해당하는 Wait는 플레이어를 대기시키지 않습니다. 색상은 게임별 로컬 상태이며 저장과 복원에는 같은 호환 모드를 사용합니다.

기본 비교 맵 `PixelCore-Dye-RGB.scx`의 첫 화면에서 왼쪽부터 9열과 10열에 분홍색과 초록색이 나타납니다. `SC4J-Colors-Probe.scx`는 텍스트와 화면 필터도 함께 바꿉니다.

SC4J의 화면 효과로 색상을 근사합니다. 실제 리마스터 클라이언트와 픽셀 단위 일치 여부는 확인하지 않았습니다. 선택 원의 추가 색상 5·6은 맵이 해당 번호를 지정했을 때 사용합니다. 플러그인 자체가 구현하지 않은 Unit Color, Minimap Color, Selection Circle Color 설정은 사용할 수 없습니다.
