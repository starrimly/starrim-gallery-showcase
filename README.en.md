[简体中文](README.md) · **English**

![Starrim Gallery · Android   /   Z30 photo review](assets/banner.svg)

# Starrim Gallery

**Unofficial fork** of [Photon Gallery](https://github.com/Bn5prS/Photon_Gallery) by Bn5prS. The original gallery, AI features and interface architecture belong to the upstream project. This edition adds a Z30 photography workflow. No affiliation with Nikon.

Photon Gallery · Copyright (C) 2024-2026 Bn5prS · [LICENSE](LICENSE) · [LICENSES.md](LICENSES.md)

Separate Nikon Z30 shots from phone photos and make your first selection on Android.

![Starrim Gallery · Interface tour](assets/tour.gif)

> Twelve of 24 synthetic landscapes have five stars. The fork’s Compose screens were rendered locally on a PC.

**Full-size screenshots**  [Review Z30 shots](assets/view-1.png) · [View top picks](assets/view-2.png) · [Find a shoot by date](assets/view-3.png) · [Choose a destination](assets/view-4.png)

## Features

| Tool | What you can do |
|---|---|
| **Source filters** | Use camera metadata to separate Z30 and phone photos. Images without a recognized model remain accessible in the full library. |
| **RAW review** | Preview embedded JPEGs and associate RAW and JPEG files by folder, base name and capture time. The preview does not develop sensor data. |
| **Photo search** | Filter by camera, lens, focal length, aperture or ISO. Try 35mm or ISO>800 to narrow a shoot. |
| **Culling** | Compare frames and mark shots for editing, completion or rejection. Non-rejected four- and five-star photos enter the portfolio. |
| **Shoot history** | Browse the calendar and shooting sessions. Break down photos by camera, lens, focal length, month or folder. |
| **Backup and import** | Export selected originals to a system-accessible folder or use WebDAV. Original files carry EXIF, so verify the destination. |

## From card reader to portfolio

1. **Import.** In Photography → Backup, choose the original-file import action. Use the Android file picker to select test images from a card reader or mounted share. New files go to `Pictures/Gallery Imports`.
2. **Filter.** Let the app read camera metadata, then select Nikon Z30. Try the Chinese query “最近七天的Z30照片” for Z30 photos added in the last seven days. The filter uses media library dates. Files stripped of model metadata may be missed.
3. **Review.** Preview the JPEG embedded in a NEF, compare compositions and flag picks or shots to edit. Non-rejected four- and five-star photos appear in the portfolio.

## Camera support and privacy

This workflow uses files accessible to Android. It requires no camera remote control or Bluetooth pairing. NEF preview quality depends on the embedded image. Original-file backups preserve EXIF, which can include location and device information. Share a sanitized copy and keep your original.

Requires Android 12 or later.


### Inside the app

<p align="center">
<a href="assets/view-1.png"><img src="assets/view-1.png" width="24%" alt="Review Z30 shots"></a>
<a href="assets/view-2.png"><img src="assets/view-2.png" width="24%" alt="View top picks"></a>
<a href="assets/view-3.png"><img src="assets/view-3.png" width="24%" alt="Find a shoot by date"></a>
<a href="assets/view-4.png"><img src="assets/view-4.png" width="24%" alt="Choose a destination"></a>
</p>

---

This preview contains documentation only. The walkthrough assumes an existing development build. No download is available here.

[Security and privacy](SECURITY.md)
