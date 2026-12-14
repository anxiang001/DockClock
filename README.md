# 靠岸时钟 0.0.3

**[下载靠岸时钟 0.0.3 APK](https://github.com/anxiang001/DockClock/releases/download/v0.0.3/DockClock-0.0.3.apk)** · Android 8.0 及以上 · [版本说明与 SHA-256](https://github.com/anxiang001/DockClock/releases/tag/v0.0.3)

靠岸时钟提供各种风格的时钟，适合手机在充电时用作桌面或床头时钟。支持 Android 8.0 及以上版本，23 款表盘均支持横竖屏，并跟随系统的 12 小时或 24 小时制。

## 各种风格的时钟

- **大字与翻页**　「暮色」「白昼」「巨字」「翻页」「墨黑翻页」
- **指针与仪表**　「银针」「星环」「经典」「电量环」「车站」「仪表」「三针」
- **字体与光影**　「纸刊」「终端」「竖读」「点阵」「极光」
- **时间与信息**　「方格」「沙漏」「世界」「月历」「月相」「双城」

「世界」和「双城」可以在表盘选择页更改城市。「月相」按日期估算月相。

两款翻页表盘显示时、分、秒，只翻动发生变化的数字。墨黑翻页只显示数字翻牌。翻片绕中轴落下并轻微回弹。三针表盘使用平滑扫秒，银针和星环也增加了秒针。关闭系统动画时，翻页和秒针直接显示当前值。

在预览下方点「配色」可选择方案，或分别设置时间、点缀和背景颜色。每款表盘单独保存颜色。进入暗光模式时应用会切换至表盘的夜间配色。

## 安装和触发

1. 下载并安装上方的 APK。打开「靠岸时钟」，选表盘，点「全屏预览」可直接看效果。待机界面上点一下即可退出。
2. 想在锁屏接上磁吸无线充电器时马上显示时钟，在应用内打开「无线充电即亮」。系统若打开权限列表，选「靠岸时钟」并允许「显示在其他应用上层」，再返回应用。通知可以查看监听状态或停止监听。每次无线充电只会唤出一次，移开充电器会关闭自动打开的时钟。若手机正在使用，时钟会等到锁屏或熄屏。 [Android 后台启动规则](https://developer.android.com/guide/components/activities/secure-bal)
3. 想用系统控制启动时机，点「系统屏保」，在手机设置里选「靠岸时钟」并设置为充电时启动。接通充电器后让屏幕自行超时。有「仅无线充电」选项的机型可在系统屏保设置里启用。 [Pixel 屏保设置](https://support.google.com/pixelphone/answer/2818748?hl=en) · [三星屏保设置](https://www.samsung.com/ae/support/mobile-devices/how-to-enable-screensaver-on-my-samsung-phone/)

磁吸充电通过 Android 报告的无线供电状态识别，普通无线充电也会触发。可用的屏保设置和锁屏唤醒行为随手机系统而异。暗光模式使用设备的环境光传感器。 [Android 电池状态说明](https://developer.android.com/reference/android/os/BatteryManager#BATTERY_PLUGGED_WIRELESS)

## 更新提醒

在「版本更新」里填入发布方的 HTTPS 清单地址，再允许通知。Android 会安排联网后的每日检查，同一新版只提醒一次。也可以手动检查，打开发布页获取 APK。清空地址可以关闭定期检查。

发布方将以下 JSON 部署至 HTTPS，并在每次发版时提高 `versionCode`。发布的 APK 使用同一包名和发行签名。发行构建也可以在 `app/src/main/res/values/strings.xml` 的 `default_update_feed` 预设清单地址。

`tools/package-update.ps1` 可从发行构建生成带版本号的 APK 和 `latest.json`。将 `-BaseUrl` 设为实际托管目录的 HTTPS 地址，上传 APK 后再更新清单。

```powershell
.\tools\package-update.ps1 -BaseUrl 'https://example.com/dockclock/' -Notes '墨黑翻页和翻片动画更新'
```

```json
{
  "versionCode": 3,
  "versionName": "0.0.3",
  "notes": "这一版的更新内容",
  "releaseUrl": "https://example.com/dockclock/releases/0.0.3"
}
```

## 构建

用 JDK 17 和 Android SDK 36 打开 Android Studio 项目，或在项目根目录运行以下命令生成调试 APK。

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

发行签名由本机的 `signing.properties` 和私有密钥提供。源码工作区中的签名文件已列入 Git 忽略清单。

## 表盘素材

- 点阵世界地图由 Natural Earth 的公共领域陆地数据绘制。 [Natural Earth 陆地数据](https://www.naturalearthdata.com/downloads/110m-physical-vectors/110m-land/) · [使用条款](https://www.naturalearthdata.com/about/terms-of-use/)
- 月面纹理来自 NASA Scientific Visualization Studio，并在应用内按月相光照重新着色。 [NASA Dial-A-Moon](https://svs.gsfc.nasa.gov/5587/)
