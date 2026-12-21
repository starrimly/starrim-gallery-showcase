[简体中文](README.md) · **English**

![Starrim Gallery · Camera roll   /   Nikon Z30   /   Android](assets/banner.svg)

# Starrim Gallery

I want the first screen of my gallery to show **photos I took**. Screenshots, recordings and downloaded images tend to bury them. I also shoot with a **Nikon Z30**, so I changed the home timeline to let me browse by camera.

**This is an unofficial fork of [Photon Gallery](https://github.com/Bn5prS/Photon_Gallery).** Bn5prS created the original gallery, on-device AI and UI architecture. My changes focus on the home timeline and the workflow from Z30 import to selection and backup. This project is independent of Nikon.

Photon Gallery · Copyright (C) 2024-2026 Bn5prS · [License](LICENSE) · [Third-party notices](LICENSES.md)

## What opens on the home screen

- **Phone photos** is the initial view. It shows stills from the phone’s camera folders and leaves out screenshots, screen recordings and videos. Photos migrated from a previous phone can appear here too.
- **Nikon Z30** appears once the index recognizes shots from the camera. Switch to this view to see just those shots. Matching RAW + JPEG pairs occupy one tile.
- **All photos** keeps screenshots, videos and pictures with missing camera metadata within reach.

The gallery remembers the last source you chose. If you selected the Z30 and no matching files remain, the home screen falls back to phone photos.

## From card reader to portfolio

Connect a reader to Android or mount a share from a PC or NAS. Choose Photography → Backup → Import originals. New files go to `Pictures/Gallery Imports`. The gallery reads camera metadata from those files. Z30 support covers imported photos, without remote camera control or automatic wireless transfer.

![Starrim Gallery · Interface tour](assets/tour.gif)

*The tour shows the Photography section. The Android UI was rendered on a PC with 24 sample illustrations and fictional camera metadata.*

Narrow a burst by focal length, aperture, shutter speed or ISO before comparing compositions. The gallery previews the JPEG embedded in a NEF so you can pick frames quickly and keep the RAW file for editing.

Four- and five-star shots appear in the portfolio unless marked as rejected. Separate editing flags let you pick up where you left off. The calendar and focal-length breakdown help you revisit a shoot.

<p align="center">
<a href="assets/view-1.png"><img src="assets/view-1.png" width="24%" alt="Review"></a>
<a href="assets/view-2.png"><img src="assets/view-2.png" width="24%" alt="Portfolio"></a>
<a href="assets/view-3.png"><img src="assets/view-3.png" width="24%" alt="Calendar"></a>
<a href="assets/view-4.png"><img src="assets/view-4.png" width="24%" alt="Backup"></a>
</p>

Export selected originals through the Android file picker or back them up to a NAS over WebDAV. Originals retain EXIF, so check location and device details before sharing. Requires Android 12 or later.

---

This repository showcases the app. Source code and installers are not included. [Security and privacy](SECURITY.md)
