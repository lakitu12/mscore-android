# MuseScore Studio for Android

把 [MuseScore Studio](https://github.com/musescore/MuseScore) 4.7 的排谱与播放引擎交叉编译到 Android，
界面复用上游的 QML 应用壳，另加一层面向触屏的平台适配。

当前状态：arm64 APK 可以启动，能新建乐谱、渲染谱面、输入音符，能导入/导出
MSCZ、MusicXML、MIDI、PDF、PNG、SVG，能通过 AAudio 播放。

## 已验证

在 Waydroid（LineageOS 20，x86_64 + arm64 转译）上：

- 完整应用壳启动，Home / Score / Publish 页面切换正常
- 新建乐谱向导：族与乐器列表、乐器搜索、Order 下拉
- 谱面渲染：谱号、拍号、休止符、小节线、标题、页码，Bravura 与 Edwin 字体均正确
- 音符输入：点谱面进入输入模式，敲 C/D/E 写入四分音符，状态栏显示
  `Note; Pitch: E5; Duration: Quarter; Voice: 1; Measure: 1; Beat: 3; Staff 1 (Flute)`
- 导入与导出：MSCZ / MusicXML(.mxl) / MIDI / PDF / PNG / SVG 双向可用，导出走系统
  文件选择器，文件非空
- 播放：顶部 transport 与命令栏都能播放，位置随时间推进；Mixer 里音轨显示
  `MS Basic`，主输出电平表随音符跳动
- 触摸：单指在谱面上拖动即平移画布（不会误移动音符），点按选中、再次点按进入文本编辑；
  编辑文本时 Android 软键盘自动弹出，退出编辑时收起
- 手机分辨率：activity 锁定横屏（`sensorLandscape`），命令栏按钮按宽度自动换行，
  Scores 页边距与底部按钮行随宽度收缩，谱面的侧栏宽度在窄屏下从 300dp 收到 260dp；
  命令栏最右的三点菜单可以开关 Palettes / Layout / Properties（dock 面板的 tab 在触摸构建里点不动）
- 多语言：APK 内置全部 70 种语言的翻译（42MB `.qm`，编进二进制资源）。系统语言为
  简体中文时启动即中文；偏好设置 → 通用 → 语言 可在「系统默认」与各语言间切换，
  重启生效（中日英实测：中文界面、切到日本語后整壳日文、切回系统默认恢复中文）

## 未完成

- 触屏细节：双指捏合缩放已在视图层接好，但尚未在真机触摸屏上验证
- 横屏手机的顶部音符工具栏比屏幕宽：按钮已缩小到 28dp，并在最左侧提供一个
  “更多”按钮，弹出可滚动的全部命令列表；工具栏本身还不会横向滑动
- transport 右端与底部状态栏右端也有少量裁剪
- MIDI 输入输出
- 音频输入的设备选择与延迟调优
- 上游的简体中文翻译本身还不完整：谱面工具栏的 Parts / Automation、偏好设置的
  Automatic updates 一节等少数条目仍显示英文（桌面版同样如此），与本移植无关

## 构建

需要 Qt 6.11.2（`android_arm64_v8a` 与 `gcc_64` 两套）、NDK 30、SDK（build-tools 36）、JDK 17。

```bash
bash scripts/build.sh all
```

分步：`deps`（拉取上游固定提交）、`patch`（打补丁）、`locale`（编译翻译）、
`configure`、`build`、`sign`。产物在 `out/MuseScoreStudio-android-arm64.apk`。

`locale` 用宿主 Qt 的 `lrelease` 把 `share/locale/*.ts` 编译成 `.qm`，放到
`$BUILD_DIR/android-locale/`，`configure` 时再编进二进制。Qt for Android 没有
LinguistTools，所以翻译在宿主机上编译；`configure` 前必须先跑过这一步。

路径都可用环境变量覆盖，见脚本开头：`MUSESCORE_SRC`、`MUSE_FRAMEWORK_SRC`、
`QT_ANDROID`、`QT_HOST`、`ANDROID_SDK_ROOT`、`ANDROID_NDK_ROOT`、`BUILD_DIR`。

## 补丁内容

`patches/` 下是两个上游仓库的 diff，基线提交记在 `BASE_COMMIT` / `FRAMEWORK_BASE`。

CMake 与平台检测：

- `GetPlatformInfo.cmake` 增加 `OS_IS_ANDROID`（MuseScore 与 muse_framework 各一份）
- `SetupConfigure.cmake` 增加 `app-android` 构建配置
- `SetupAndroidDependencies.cmake` 重写 Android 的依赖来源，见下
- `src/app` 的安装规则与 QML 静态插件注册

依赖来源需要替换的原因：`muse_deps` 只发布 linux / windows / macos / wasm 的预编译库，
Android 没有对应产物。

| 依赖 | 来源 |
|---|---|
| zlib | NDK sysroot |
| freetype / libpng | Qt 自带的静态库（`Qt6FreetypePrivate`、`libQt6BundledLibpng`） |
| harfbuzz | 源码编译；Qt 自带的版本没有 `hb-ft.h`，而谱面排版要通过 hb-ft 塑形 |
| picojson / pugixml / utfcpp / KDDockWidgets | FetchContent 拉源码交叉编译 |

平台判定：

- `Q_OS_LINUX` 在 Android 上同样为真，十七个文件因此走进 Linux 分支，其中
  `main.cpp` 会强制 `QT_QPA_PLATFORM=xcb`，应用直接 abort。全部改为同时排除 `Q_OS_ANDROID`
- `guiApplication` 的窗口 QML 路径增加 `android` 分支，否则永远加载 linux 壳
- 字体扫描增加 Android 分支（没有系统级 SMuFL 目录）

构建期：

- QML 模块是静态库，必须 `qt_import_qml_plugins`，否则引擎里没有任何 `Muse.*` 模块
- DevTools 页面里 MuseSounds 与 Extensions 的引用改为 `Loader` 按 URL 加载：
  这两个模块在精简构建下没有对应类型，内联声明会让整个应用壳加载失败
- network 与 cloud 必须开启，Scores 页面的 QML 无条件引用云端类型

音频：

- `framework/audio/driver/platform/android/androidaudiodriver.*`：AAudio 低延迟输出，
  PCM float 回调，打开后把流的实际采样率/声道数回填给引擎；CMake 的 `OS_IS_ANDROID`
  分支链接 `aaudio` 与 `log`，`AudioDriverFactory` 注册它，`audioconfiguration` 里把它
  设为 Android 的默认驱动
- 播放引擎需要名为 `MS Basic` 的 SoundFont。Android 上没有可写的安装目录，
  `soundFontDirectories()` 增加应用私有目录，启动时把 APK 里的
  `assets/sound/MS Basic.sf3` 解包到 `<应用数据>/soundfonts/`，音频引擎随后扫描加载
- Android 命令栏增加 Play 按钮，直接派发 `command://playback/play-toggle`
- 触摸：`QMouseEvent::source() == Qt::MouseEventSynthesizedBySystem` 的拖动一律解释为
  平移画布，避免手指划过音符时改谱；文本编辑开始/结束时显式调用
  `QInputMethod::show()/hide()`，否则自绘谱面视图不会唤起软键盘
- Android 的默认 UI 字号从 12 提到 16（`UiConfiguration::defaultFontSize()`），
  否则按钮与列表文字在手机上过小
- 手机分辨率：自定义 `android/AndroidManifest.xml` 把 activity 锁成
  `sensorLandscape`；命令栏用 Flow 自动换行并带 Panels 菜单（dock 面板的 tab 在
  触摸构建里点不动，改由命令栏直接派发 `command://dock/toggle`）；Scores 页边距与
  底部按钮行随宽度收缩；谱面侧栏宽度在窄屏下从 300dp 收到 260dp
- 音符工具栏：手机窄屏下按钮从 32dp 缩到 28dp，最左侧加“更多”按钮，弹出
  可滚动的全部命令列表（工具栏本身仍不可横向滑动）

多语言：

- `app-android` 配置里原本关掉了 `MUSE_MODULE_LANGUAGES`（上游认为 Android 上没有
  可写的 `share/locale` 目录），本移植把它打开
- 翻译 `.qm` 由 `scripts/build.sh locale` 在宿主机上生成，`src/app/CMakeLists.txt`
  的 Android 分支按 `$BUILD_DIR/android-locale/*.qm` 编成 Qt 资源 `:/locale`，
  `LanguagesConfiguration::languagesAppDataPath()` 在 Android 上指向该资源目录；
  用户下载的语言更新仍在真实的应用数据目录里，并且优先于内置版本
- 资源目录不能用 `scanFiles` 枚举，`LanguagesService::doLoadLanguage()` 在 Android
  上按 `languages.cfg` 的 `resource_names` 直接拼文件名查找
- 系统语言在 Android 上是 BCP 47 标签（`zh-Hans-CN`），`effectiveLanguageCode()`
  增加一步「去掉 script 子标签再匹配」，否则系统语言为中文时会退回英文

工具链：

- 用 NDK 30（clang 21）。NDK 29 的 clang 20 编译 `qmlpluginapi.cpp` 时前端段错误，
  与优化等级无关
- Release 用 `-O2` 而不是默认的 `-O3`

## 许可

MuseScore Studio 及其框架代码是 GPL-3.0-only。本仓库的补丁与脚本同样以 GPL-3.0-only 发布。