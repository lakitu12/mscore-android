# MuseScore Studio for Android

[![Build Android APK](https://github.com/lakitu12/mscore-android/actions/workflows/build.yml/badge.svg)](https://github.com/lakitu12/mscore-android/actions/workflows/build.yml)

> **非官方项目。** 这是社区独立维护的移植，与 MuseScore 项目、MuseScore Limited
> （Muse Group）没有隶属关系，也没有获得其授权、赞助或支持。MuseScore 的名称与图标
> 归各自所有者，官方 Android 版本与支持渠道请以 [musescore.org](https://musescore.org) 为准。
> 使用本移植遇到的问题请提到本仓库的 Issue，不要联系官方支持。

把 [MuseScore Studio](https://github.com/musescore/MuseScore) 4.7.8 的排谱与播放引擎交叉编译到 Android，
并为触屏重写应用壳。

可以直接安装的 APK 在 [Releases](../../releases)：`arm64` 版给手机，`x86_64` 版给模拟器或 waydroid。
已实现新建与编辑乐谱、音符输入、MSCZ / MusicXML / MIDI 导入、MSCZ / MusicXML / MIDI /
PDF / PNG / SVG 导出、AAudio 播放、MIDI 输入输出、70 种界面语言、软键盘文本输入与双指缩放。

## 前端结构

Android 端的外壳从 4.7.8 的单 Activity QML 应用改成了原生 Kotlin + AndroidX 的多 Activity：

| Activity | 内容 |
|---|---|
| `HomeActivity`（启动页） | 最近乐谱列表、新建乐谱、打开乐谱（系统文件选择器，导入到应用私有目录）、设置入口 |
| `InstrumentPickerActivity` | 原生乐器选择：搜索、乐器组筛选条、多选列表。数据来自 `patches/android/assets/instruments.json`（`scripts/gen_instruments.py` 从 `share/instruments/instruments.xml` 生成，中文名取自 `share/locale/instruments_zh_CN.ts`） |
| `SettingsActivity` | 原生设置页：浅色 / 深色主题（写入 MuseScore 的 INI，引擎运行时通过 `IUiConfiguration` 立即跟随切换）、界面与引擎语言（AppCompat 应用语言立即切换，引擎语言下次启动生效）、清空最近乐谱 |
| `ScoreActivity` | 唯一启动 Qt 运行时的 Activity（继承 `QtActivity`）。原生顶栏（返回、标题、撤销、重做、菜单）、原生走带条（回到开头、播放/暂停、循环、音符输入开关）和原生音符条（音名、时值、附点、休止、变音、连音线、圆滑线）叠在引擎渲染的谱面画布上；菜单可打开符号面板 / 属性 / 版面 |

引擎生命周期：`ScoreActivity` 常驻，从乐谱按返回只是把 `HomeActivity` 提到前台，不销毁 `ScoreActivity`，
Qt/MuseScore 引擎与当前乐谱保留在内存里。再次从主页打开乐谱或新建乐谱时复用同一个 `ScoreActivity`，
由 JNI 让引擎先处理旧项目（有改动或新建的乐谱先保存到 `files/scores/`）再加载新项目。
退出应用（主页按返回）或系统结束进程时引擎才结束。

谱面画布仍是引擎的 `NotationView`（QML）。`MobileNotationEditor.qml` 在原生模式下隐藏自己的上下栏，
画布底部按 `AndroidCommandBar.nativeBottomInset` 让出原生走带条/音符条的高度，顶栏让出 46dp。

JNI 桥（`EngineBridge.java` + `AndroidCommandBar`）提供：命令派发、标题与音符输入状态回调、
打开/新建/保存乐谱、切换主题、面板开关与切换乐谱后的缩放重适配。`patches/android/` 下带一份自己的 `build.gradle`
（AndroidX AppCompat / RecyclerView / Material 依赖，AGP 9 内置 Kotlin），由构建脚本复制到上游的 `android/`。

## 功能

- 首页只显示最近乐谱与操作行，侧边栏不再占用谱面宽度
- 新建乐谱：原生乐器选择 Activity，可按组筛选、搜索并多选；完成后创建 4/4、C 大调、
  32 小节、四分音符 = 120 的新乐谱
- 谱面渲染：谱号、拍号、休止符、小节线、标题、页码，Bravura 与 Edwin 字体
- 导入：系统文件选择器返回的 `content://` 由原生界面复制到应用私有目录（`files/scores/`）后再交给引擎，
  MSCZ、MusicXML、MIDI 均可
- 音符输入：走带条最右的铅笔按钮（或按 N）进入输入模式，音符条随即出现；
  点 `C`/`D` 写入当前时值的音符，蓝色光标随输入前进
- 面板：顶栏菜单里的符号面板 / 属性 / 版面打开引擎的 `MobilePanelSheet`；
  面板打开时原生走带条与音符条让位隐藏，按返回键先关面板而不是回主页；
  从主页重新打开乐谱会自动关闭面板并重新适配缩放
- 播放：走带条播放后位置推进、谱面自动跟随滚动；Mixer 里音轨显示 `MS Basic`
- 后台播放：播放时启动 `mediaPlayback` 前台服务（通知栏可见），切到后台或锁屏后声音继续；
  暂停或停止时服务退出。这是 Android 17 的硬性要求——targetSdk 37 的应用在后台播放音频
  必须有带 while-in-use 能力的前台服务，否则系统会把媒体流静音
- 输入跟随：光标走出视口时视图滚到光标（放在视口上方三分之一处），光标在视口内时画布不动
- 触摸：单指拖动平移画布，点按选中、再次点按进入文本编辑；长按音符弹出上下文菜单；
  编辑文本时 Android 软键盘自动弹出并可直接输入数字（连音符、力度、速度标记）
- 保存：原生保存。新建乐谱首次保存写入 `files/scores/Unnamed-<时间戳>.mscz`，
  已有文件的乐谱保存回原路径；切换乐谱前自动保存当前有改动的项目
- 偏好设置：原生设置 Activity 提供浅色 / 深色主题、界面与引擎语言、清空最近乐谱；
  其余偏好设置页面仍在上游 QML 抽屉里，尚未迁移
- 多语言：APK 内置全部 70 种语言的翻译，系统语言为简体中文时启动即中文；原生界面提供
  中英文文案，原生设置页的语言列表取自 `share/locale` 对应的 `languages.json`；
  切换后原生界面立即更新，乐谱窗口语言在下次启动应用后生效
- 系统栏：Android 15+ 对 targetSdk 35+ 的应用强制 edge-to-edge，原生界面按
  WindowInsets 给状态栏、导航栏、刘海和软键盘让位（更早的系统由装饰层让位，同一段代码取到 0）；
  ScoreActivity 的原生顶栏/底栏同样避让，状态栏、导航栏与刘海的高度经 nativeTopInset /
  nativeBottomInset / nativeLeftInset / nativeRightInset 传给 QML 画布和面板（Qt
  ApplicationWindow 自带的安全区让位已关闭，避免双倍留白）
- 屏幕方向：不锁定方向，跟随系统的自动旋转设置与旋转锁

## 已知限制

- 原生音符条覆盖音名、时值、附点、休止、变音、连音线、圆滑线；力度、声部、
  钢琴键盘尚未迁移
- 偏好设置除主题外的页面、导出 / 另存为对话框仍依赖上游 QML 实现，暂未接回原生入口
- 面板抽屉一次只显示一个面板，分隔线不能拖动
- MIDI 输入输出已可用，但设备下拉列表尚未在接了 MIDI 外设的真机上确认设备名
- 音频输入的设备选择与延迟调优未做
- 上游的简体中文翻译本身还不完整：谱面工具栏的 Parts / Automation、偏好设置的
  Automatic updates 一节等少数条目仍显示英文（桌面版同样如此），与本移植无关

## 安装

从 [Releases](../../releases) 下载对应 ABI 的 APK：

| 文件 | 用途 |
|---|---|
| `MuseScoreStudio-android-arm64.apk` | Android 10（API 29）及以上的 arm64 手机或平板 |
| `MuseScoreStudio-android-x86_64.apk` | x86_64 模拟器或 waydroid |

```bash
adb install -r MuseScoreStudio-android-arm64.apk
```

APK 的包名是 `me.lakitu.musescore`。更早的预览版用的是 `org.qtproject.example.mscore`，
Android 会把两者当成不同的应用，旧包不会被覆盖，也不会自动卸载。

APK 由本仓库用固定的自签名证书（CN=lakitu）签名。它和官方 MuseScore 应用的签名不同，
安装前如果装过官方版或更早的预览版，需要先卸载。

## 构建

需要 Qt 6.11.2（`android_arm64_v8a`、`android_x86_64` 与 `gcc_64`）、NDK 30（30.0.14904198）、
Android SDK（platform 37 与 build-tools 37，最低支持 API 29）、JDK 17。`deps` 会从 GitHub 克隆上游仓库，
首次构建还要下载并交叉编译一部分依赖源码。

```bash
bash scripts/build.sh all              # arm64，给手机
ARCH=x86_64 bash scripts/build.sh all  # x86_64，给 waydroid 或模拟器
```

分步：`deps`（拉取上游固定提交）、`patch`（打补丁）、`locale`（编译翻译）、
`configure`、`build`、`sign`。产物在 `out/MuseScoreStudio-android-<arch>.apk`，
x86_64 用单独的构建目录 `build/mscore-x86_64`。

x86_64 那一份是为 waydroid 准备的：arm64 包在同一台机器上要经 arm64 转译层执行，
转译层在 Qt 的文本渲染路径上会崩（进入输入模式或连续输入十几个音符即 SIGSEGV，
调用栈落在 `libQt6Gui` 内部），拿它测输入和滚动会一直被打断。
同一份代码编成 x86_64 原生执行就正常。

`locale` 用宿主 Qt 的 `lrelease` 把 `share/locale/*.ts` 编译成 `.qm`，放到
`$BUILD_DIR/android-locale/`，`configure` 时再编进二进制。Qt for Android 没有
LinguistTools，所以翻译在宿主机上编译；`configure` 前必须先跑过这一步。

路径都可用环境变量覆盖，见脚本开头：`MUSESCORE_SRC`、`MUSE_FRAMEWORK_SRC`、
`QT_ANDROID`、`QT_HOST`、`ANDROID_SDK_ROOT`、`ANDROID_NDK_ROOT`、`BUILD_DIR`。

推送 `v*` 标签时，[GitHub Actions](.github/workflows/build.yml) 会构建 arm64 与 x86_64
两个 APK 并自动创建 release；也可以在 Actions 页面手动触发，只产出构建产物。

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
- `AndroidCommandBar`：给触摸壳派发命令与切换页面的入口。命令走 `CommandQuery`
  而不是裸 `Command`，否则只能命中 API 命令，UI 命令（`toggle-note-input/default`
  这类别名）会被忽略且没有任何报错
- 首启向导与欢迎对话框在 Android 上不再打开：两者都是固定尺寸的桌面窗口，
  手机上被裁到无法完成
- 触摸：`QMouseEvent::source() == Qt::MouseEventSynthesizedBySystem` 的拖动一律解释为
  平移画布，避免手指划过音符时改谱；文本编辑开始/结束时显式调用
  `QInputMethod::show()/hide()`，否则自绘谱面视图不会唤起软键盘
- 音符输入模式下的手势：桌面版按下即写入音符，手机上同一个按下既要写音符又要
  滚谱。Android 构建改成 `NOTE_INPUT_TAP_ON_RELEASE`：按下只记录起点，松手时
  移动未超过阈值才写音符（`putNoteAt`），超过了就当作平移画布
- 崩溃日志：Android 构建接管了 `SIGSEGV`/`SIGILL`/`SIGFPE`/`SIGABRT` 和
  `std::set_terminate`。信号处理走 `SA_SIGINFO`，从 `ucontext` 取崩溃 PC 和 LR
  （在 handler 里调 `_Unwind_Backtrace` 只能拿到 handler 自己的栈），未捕获异常
  则打印 `what()` 和 `_Unwind_Backtrace` + `dladdr` 展开的帧。输出都在 logcat
  的 `MSCrash` 标签，每帧给出 `模块 + 相对偏移`，可用 NDK 的 `llvm-addr2line`
  对构建目录里未 strip 的 `.so` 反查
- 导入缓存：系统选择器给的是 `content://.../document/17` 这种没有扩展名的 URI，
  导入前要按 `OpenableColumns.DISPLAY_NAME`（退到 MIME 类型）补出文件名，
  否则导入器一律报「未知文件类型」
- Android 的默认 UI 字号从 12 提到 16（`UiConfiguration::defaultFontSize()`），
  否则按钮与列表文字在手机上过小
- 手机方向：自定义 `android/AndroidManifest.xml` 不锁方向（`sensor`）。触摸壳的
  布局随窗口宽度收缩，竖屏和横屏都能用；A4 纵版乐谱在竖屏下按页宽适配，
  横屏则保持 100%，旋转时按新窗口形状重新适配（`MobileNotationEditor`）
- 矮窗口首页：横屏只剩约 270dp 的内容高度，桌面间距（46dp 边距、标题行、
  标签行、24dp 间隔）会把乐谱挤出页面。`ScoresPage` 增加 `compactHeader`
  （触摸壳在高度小于 420dp 时打开），收紧边距；此时最近乐谱改用列表视图，
  并隐藏列表的列头与"新建乐谱"行（底部动作栏已有"新建"）
- 列表行的右键菜单：上游 `ScoreListItem` 用一层只接受右键的 `MouseArea`
  覆盖整行，触摸合成的鼠标事件会被这层吞掉，导致列表行点不开。改为
  `ListItemBlank.acceptRightClick` 让行本身接受右键，右键分派交给
  `ScoresListView` 的 `onClicked(mouse)` → `handleRightClick`
- 走带条：手机宽度放不下桌面播放工具栏的全部字段（按钮组 + 时间 + 小节/拍 +
  速度刚好压到音符输入的铅笔按钮上）。`PlaybackToolBar` 增加 `compact`，
  触摸壳在宽度小于 520dp 时打开，隐藏小节/拍号字段，保留按钮、时间与速度；
  `MobileNotePad` 的时长行在末尾渐隐，提示还能横向滑动
- 触摸壳：新的 `Main.qml` 用 `MobileWindowContent` 取代桌面 `WindowContent`，
  页面只保留 `musescore://home` 与 `musescore://notation` 两个；`NotationView`
  增加 `compactMode`，隐藏页签条
- 输入时跟随光标：上游的自动平移按整个系统（`showRect` 用到系统高度）判断，
  手机视口比一个系统还小，于是要么不滚（光标走到屏幕外），要么整页跳走。
  `AbstractNotationPaintView::ensureNoteInputCursorVisible()` 改为跟光标本身：
  光标已经在视口内就不动画布，走出视口才滚，并把它放在视口上方三分之一处
- 新建乐谱对话框：内容是固定的 1024×600，手机上比屏幕还宽，底部的乐器说明
  换行后盖住「取消/下一步/完成」，按钮点不到。Android 窄屏按屏幕尺寸放开，
  隐藏说明文字并收窄按钮；乐器列表单击即加入乐谱（桌面上是双击）
- 触摸壳菜单补上缩放（放大、缩小、整页）：页面按 100% 显示时一屏放不下整页，
  没有缩放就没法看全
- 偏好设置对话框：桌面版是 880×640 的窗口加 220dp 页面栏，竖屏可用宽度只有
  393dp，页面栏吃掉一大半，剩余内容区放不下按 208dp 桌面列宽排的控件，右边一列
  被推出对话框。窄于 700dp 时改为两屏导航：列表铺满，点条目切到该页并显示返回
  箭头；页面内容改单列，边距与控件宽度按页宽计算。页面标题与图标由
  `PreferencesModel::availablePages()` 一并提供
- 弹出菜单：菜单宽度按内容算，中文标题加上右侧的 `Ctrl+…` 快捷键列在竖屏下会把
  弹层的左边缘推出屏幕。Android 上把 `desiredWidth` 压到 `Screen.width - 24`，
  并隐藏快捷键列——手机没有硬件键盘，这一列只是占宽度
- 对话框旋转：`DialogView::updateGeometry` 会把算好的几何写回 `contentWidth/Height`，
  这切断了 QML 的尺寸绑定，窗口打开后再旋转屏幕就停在旧方向的大小上。`StyledDialogView`
  的内容尺寸改绑 `implicitWidth/Height`（不再跟着 `contentBody.width`，后者是容器自身
  的宽度，绑定会解到桌面尺寸）；`DialogView` 在 Android 上跟踪屏幕几何与主窗口尺寸变化
  重跑几何计算。新打开的对话框按当前方向排版；已经开着的对话框在旋转后仍可能保持旧
  排版，关掉重开即可
- 通用警告与确认对话框：文本列原本上限 420dp，竖屏只有 393dp，一行长句（例如关闭
  乐谱前的保存确认）被裁在右边缘，最右边的按钮整个落在窗口外。`StandardDialogPanel`
  增加 `maxWidth`，`StandardDialog` 按 `Screen.width - margins * 2` 传入，图标占位
  之后文本折行、按钮盒收到可用宽度内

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

本项目的 Android 壳、补丁、脚本与文档以 **GNU General Public License version 3**
（GPL-3.0-only）发布，与上游 MuseScore Studio 一致。完整文本见 [LICENSE](LICENSE)。

上游 MuseScore Studio 与 muse_framework 的版权归 MuseScore Limited and others，
同样以 GPL-3.0-only 授权。分发的 APK 还包含以下第三方组件：

| 组件 | 许可证 |
|---|---|
| Qt 6 | LGPL-3.0 / GPL-3.0 |
| MS Basic 音色（`MS Basic.sf3`） | MIT |
| Bravura、Edwin 等 SMuFL 字体 | SIL Open Font License 1.1 |
