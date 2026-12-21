**简体中文** · [English](README.en.md)

![Starrim Gallery · Camera roll   /   Nikon Z30   /   Android](assets/banner.svg)

# Starrim Gallery

我希望打开图库，先看到自己拍的照片。手机里每天都会多出截图、录屏和下载的图片，真正想回看的那几张反而容易被挤下去。我也常用 **尼康 Z30**，所以在这个版本里，我把首页改成了按拍摄来源浏览。

**这是 [Photon Gallery](https://github.com/Bn5prS/Photon_Gallery) 的非官方衍生版。** 原图库、端侧 AI 和界面架构来自 Bn5prS。我主要改了首页的照片分类，以及从 Z30 导入、选片到备份的流程。与尼康官方无关联。

Photon Gallery · Copyright (C) 2024-2026 Bn5prS · [原项目许可](LICENSE) · [第三方声明](LICENSES.md)

## 首页打开后能看到什么

- **手机拍摄** 是首次打开的默认视图。它从手机相机目录里挑出照片，排除截图、录屏和视频。换过手机也没关系，迁移过来的旧手机原片可以一起看。
- **Nikon Z30** 在图库识别到这台相机拍的照片后出现。切到这里，就能只看 Z30 的片子。用 RAW + JPEG 双格式拍摄时，能配成对的照片在这个视图里只占一格。
- **全部照片** 保留完整的浏览入口。找截图、视频，或者机型信息已经被清掉的图片时，切回来就行。

首页会记住上次选的来源。如果选过 Z30，后来本机没有可识别的 Z30 照片了，就回到「手机拍摄」。

## 从读卡器到作品集

把读卡器接到 Android 设备，或先挂载电脑和 NAS 的共享目录。在「摄影 → 备份 → 导入原片」里选文件。导入的照片放在 `Pictures/Gallery Imports`，图库根据拍摄信息识别来源。这里的 Z30 联动从读取照片文件开始，不包含相机遥控或无线自动传图。

![Starrim Gallery · 界面演示](assets/tour.gif)

*动图展示「摄影」页。24 张风景插画和拍摄参数都是示例数据，页面由本分支的 Android 界面代码在电脑上渲染。*

同一个场景拍了十几张，可以按焦距、光圈、快门或 ISO 缩小范围，再对比构图。NEF 优先读取内嵌 JPEG 来预览，方便快速挑片。预览效果取决于相机写入的图像，后期调色仍然可以回到 RAW 原片。

选中喜欢的照片，打四星或五星，未标为淘汰的片子就会进入作品集。「待修图」和「已修图」单独记录，方便隔几天回来继续。还可以按拍摄日历找回某次出行，查看常用焦距的分布。

<p align="center">
<a href="assets/view-1.png"><img src="assets/view-1.png" width="24%" alt="选片"></a>
<a href="assets/view-2.png"><img src="assets/view-2.png" width="24%" alt="作品集"></a>
<a href="assets/view-3.png"><img src="assets/view-3.png" width="24%" alt="拍摄日历"></a>
<a href="assets/view-4.png"><img src="assets/view-4.png" width="24%" alt="原片备份"></a>
</p>

选好的原片可以导出到系统文件选择器能访问的目录，或通过 WebDAV 备份到 NAS。原片会保留 EXIF，分享前记得检查位置和设备信息。适用于 Android 12 及以上。

---

这里只展示功能和界面，暂不提供源码或安装包。[安全与隐私](SECURITY.md)
