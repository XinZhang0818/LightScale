# 光尺测光

用 Android 手机测量画面平均曝光（EV100）、照度（lux）、亮度（nit）和相关色温（K）。应用离线运行，无联网权限，不保存照片。读数适合现场参考，未经校准时无法保证绝对精度。

**[下载光尺测光 APK](https://github.com/XinZhang0818/LightScale/releases/latest/download/LightScale.apk)** · [查看版本说明与校验值](https://github.com/XinZhang0818/LightScale/releases/latest)

支持 Android 8.0 及以上。下载后打开 APK 安装。相机测光需要相机权限，照度和色温需要相应的硬件传感器。部分手机只能使用其中几项功能。

## 使用

| 顶部模式 | 测量范围 | 操作 |
| --- | --- | --- |
| 平均曝光 | 后摄整个取景画面，显示一个 EV100 | 对准场景，等自动曝光稳定后锁定。换构图时画面平均会改变。 |
| 照度 Lux | 系统默认光线传感器，单位 lx | 将屏幕与受光面平行，测桌面时屏幕朝上平放。避免用手或身体遮住光线。这个模式关闭相机。 |
| 亮度 nit | 后摄中央正方形，边长约为画面短边的 20% | 让均匀目标填满方框。测屏幕时镜头正对屏幕，避免反光。1 nit 等于 1 cd/m²。 |
| 色温 K | 屏幕一侧的相关色温传感器，单位 K | 把手机置于被照位置，屏幕朝向来光。不要遮挡屏幕顶部，避开有色表面的强反射。这个模式关闭相机。 |

四个模式的底部都只有一个按钮。点「锁定读数」暂停采样，点「继续测光」恢复。切换模式会恢复实时测量。右上角的「减少透明度」直接切换模式栏和相机状态标签的背景，切换时保留当前读数和锁定状态。相机页因为过亮、过暗或缺失图像而没有可靠读数时，显示提示和横线。

## 读数的含义

- Lux 来自 Android TYPE_LIGHT。光感的受光方向、光谱响应、校正算法和量程由设备决定。传感器可以只在读数变化时上报。光感独立于前后摄像头，照度不参与曝光和亮度计算。
- 平均曝光采用等面积的 128 × 96 取样网格（输入更小时按实际尺寸限制），以相机回传的快门秒数 t、光圈 N、含后级增益的有效 ISO S 算出基准 B = log₂(N²/t × 100/S)。同一时间戳的 YUV 按默认 JFIF 反算 sRGB，再转为相对线性亮度 Y。以 0.18 为中灰参考，EV100 ≈ B + mean(log₂(max(Y, 0.001)/0.18)) + log₂(相机校准倍率)。结果取最近五个有效帧的中位帧以减少抖动。平均指画面空间，不代表一段时间或镜头外的全部环境。该思路接近 UE Auto Exposure Basic，手机的成像处理与 UE 场景线性缓冲不同，无法保证结果完全相同。
- nit 仅使用中心框内像素，线性亮度先做算术平均。估计亮度 = 2^(B−3) × mean(Y) / 0.18 × 相机校准倍率，反射式测光常数 K = 12.5。框外高亮可能通过厂商自动曝光和色调映射间接影响结果。亮度和照度没有固定换算比例。

## 色温测量

色温模式使用部分小米手机提供的屏幕侧传感器接口 `xiaomi.sensor.front_cct_strm` 和 `xiaomi.sensor.front_cct`。取传感器事件的第一个值作为相关色温（CCT），默认使用连续上报，未能启动或超时则尝试变化上报。厂商事件的格式可能随设备和系统版本改变。缺少兼容接口时会显示提示，不调用摄像头估算，也不从 lux 换算色温。

连续数据取最近 5 个有效样本的中位数，至少收到 3 个有效样本才显示。只在数值发生变化时上报的传感器直接使用当前有效值。按 50 K 取整，显示步长不代表仪器精度。1,000 至 20,000 K 是应用的异常值过滤范围，弧线颜色只是冷暖示意，低于 2,000 K 或高于 10,000 K 时指针停在端点，请看中央数字。

若同时读到的光感照度低于 1 lx，应用暂不显示色温，低于 10 lx 时提醒读数仅供参考。这两个阈值是界面提示策略。混合照明下读数代表手机位置接收到的综合光线，无法分离每盏灯的色温。饱和彩光的 K 值不宜作为灯光颜色依据。请用专业仪器核对绝对精度。

## 测量限制

首次安装使用默认倍率 1。覆盖安装会沿用原先的照度和相机亮度倍率。应用不再提供校准面板，也不会保存新的历史读数。光谱、亮度范围、屏幕频闪和手机的影像处理都会影响精度。测量结果只作参考，准确度需通过标准仪器核对。

## 构建

使用 JDK 17、Android SDK 35、Build Tools 35.0.0 和 Gradle 8.11.1。用 Android Studio 打开项目，或设置好 JAVA_HOME 和 ANDROID_HOME 后，在项目根目录用 PowerShell 运行以下命令。

```powershell
.\gradlew.bat assembleDebug lintDebug
.\gradlew.bat -Punsigned assembleRelease lintRelease
```

调试包在 `app/build/outputs/apk/debug/`，未签名的发布包在 `app/build/outputs/apk/release/`。自行分发时需使用自己的密钥签名。GitHub 发布包的应用 ID 为 `cn.notechnoart.lumen.community`，仅支持相同签名的覆盖更新。

## 离线算法检查

使用 JDK 17 和本地 SDK，PowerShell 在工程目录运行下列命令。

```powershell
$jar = Join-Path $env:ANDROID_HOME 'platforms/android-35/android.jar'
$src = 'app/src/main/java/cn/notechnoart/lumen'
New-Item -ItemType Directory -Force -Path build/checks | Out-Null
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp $jar -d build/checks "$src/Photometry.java" "$src/CameraMeter.java" "$src/FrameAverage.java" "$src/KelvinFilter.java" checks/CheckKelvin.java checks/CheckPhotometry.java checks/CheckFrameAverage.java
& "$env:JAVA_HOME/bin/java.exe" -cp "$jar;build/checks" cn.notechnoart.lumen.CheckPhotometry
& "$env:JAVA_HOME/bin/java.exe" -cp "$jar;build/checks" cn.notechnoart.lumen.CheckFrameAverage
& "$env:JAVA_HOME/bin/java.exe" -cp "$jar;build/checks" cn.notechnoart.lumen.CheckKelvin
```

检查包括色温异常值过滤、取整、窗口重置、读数换算、校准、异常参数、中央与角落的同面积亮区、仅改变中心框外的亮度、半黑半白的线性平均和越界提示。合成画面验证计算范围，不代表真机绝对精度。

## 资料

- [Android 环境传感器](https://developer.android.com/develop/sensors-and-location/sensors/sensors_environment)
- [Android Camera2 成像流程与 YUV 格式](https://developer.android.com/reference/android/hardware/camera2/package-summary)
- [Android Camera2 后级增益](https://developer.android.com/reference/android/hardware/camera2/CaptureResult#CONTROL_POST_RAW_SENSITIVITY_BOOST)
- [Filament 测光公式](https://google.github.io/filament/main/filament.html#exposure)
- [Epic Games 自动曝光](https://dev.epicgames.com/documentation/en-us/unreal-engine/auto-exposure-in-unreal-engine)
