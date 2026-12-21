**简体中文** · [English](README.en.md)

![Starrim Gallery · Android   /   Z30 photo review](assets/banner.svg)

# Starrim Gallery

**非官方衍生版**，基于 Bn5prS 的 [Photon Gallery](https://github.com/Bn5prS/Photon_Gallery)。原图库、端侧 AI 和界面架构来自上游，本分支扩展了 Z30 摄影工作流。与尼康官方无关联。

Photon Gallery · Copyright (C) 2024-2026 Bn5prS · [LICENSE](LICENSE) · [LICENSES.md](LICENSES.md)

把尼康 Z30 拍的照片和手机随拍分开，在手机上完成第一轮选片。

![Starrim Gallery · 界面导览](assets/tour.gif)

> 24 张合成风景样片中，12 张获五星。界面由本分支 Compose 代码在电脑上离线渲染。

**查看高清截图**　[Z30 选片](assets/view-1.png) · [星级作品集](assets/view-2.png) · [拍摄日历](assets/view-3.png) · [原片备份](assets/view-4.png)

## 核心功能

| 功能 | 能做什么 |
|---|---|
| **来源分类** | 根据机型信息分开手机和 Z30 照片。机型缺失时保留在全部照片中，避免按目录名误认相机。 |
| **原片预览** | 读取 NEF 内嵌 JPEG 快速看片，利用目录、文件主名和拍摄时间关联 RAW 与 JPEG。预览不等同于完整 RAW 显影。 |
| **摄影搜索** | 按机型、镜头、焦距、光圈或 ISO 查询。试试 35mm 或 ISO>800，快速缩小要检查的范围。 |
| **选片与作品集** | 比较近似画面，标记待修图、已修图或待淘汰。四星和五星且未淘汰的照片自动进入作品集。 |
| **拍摄回顾** | 按日历与拍摄活动回看照片，统计设备、镜头、焦距、月份与文件夹分布。 |
| **备份与导入** | 选择原片后导出到系统可访问的目录，或使用 WebDAV 备份。传输原片会携带 EXIF，请先核对目的地。 |

## 从读卡器到作品集

1. **导入**　在「摄影 → 备份」选择「导入原片」，通过 Android 文件选择器从读卡器或已挂载的共享目录选择测试照片。新增文件保存到 `Pictures/Gallery Imports`。
2. **筛选**　等待读取拍摄信息，按 Nikon Z30 来源筛选。也可试搜「最近七天的Z30照片」，时间按媒体入库日期计算。机型信息被清除的文件可能无法归类。
3. **选片**　预览 NEF 内嵌的 JPEG，比较相似构图，标记「精选」或「待修图」。未淘汰的四星和五星照片会进入作品集。

## 联动范围与隐私

本分支处理 Android 能访问的文件。以上流程不需要相机无线遥控或蓝牙配对。NEF 预览效果取决于文件内嵌图像。备份原片会保留 EXIF，可能包含位置和设备信息。分享前请另存脱敏副本，保留自己的原片。

适用于 Android 12 及以上系统。


### 界面细节

<p align="center">
<a href="assets/view-1.png"><img src="assets/view-1.png" width="24%" alt="Z30 选片"></a>
<a href="assets/view-2.png"><img src="assets/view-2.png" width="24%" alt="星级作品集"></a>
<a href="assets/view-3.png"><img src="assets/view-3.png" width="24%" alt="拍摄日历"></a>
<a href="assets/view-4.png"><img src="assets/view-4.png" width="24%" alt="原片备份"></a>
</p>

---

此预览仅含文档。体验步骤适用于已有开发版的用户，当前不提供下载。

[安全与隐私](SECURITY.md)
