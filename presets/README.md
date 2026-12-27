# Presets for Bluetooth+

Bluetooth+ (0.41 or newer) shows what [presets.json](presets.json) lists under **Setup > Look > Presets**: idle videos, wallpapers, icon packs and apps. It only downloads and changes something after a yes on the unit.

The items in the list now are samples. Replace them with your own.

## Add an item

1. Put the file where it has a direct link. For videos and apps, a [release](https://github.com/alsh3la/AndroidCar/releases/new) of this repository works well (up to 2 GB a file): attach the file, publish, then copy its link. Anyone can download it, so only upload what you may share.
2. Open [presets.json](https://github.com/alsh3la/AndroidCar/edit/main/presets/presets.json), copy one block from `{` to `}`, and change it. Put a comma between two blocks, and none after the last one.
3. Commit. The unit reads the list each time the page opens. GitHub can take about five minutes to show a change.

```json
{
  "id": "city-night",
  "type": "idle",
  "name": "City at night",
  "about": "A slow drive through the city.",
  "preview": "https://example.com/city.jpg",
  "url": "https://example.com/city.mp4"
}
```

| Part | What it is |
| --- | --- |
| `id` | A name of its own for each item: letters, digits, `-` and `_`. Keep it when you only correct an item. |
| `type` | `idle`, `wallpaper`, `icons` or `app` |
| `name`, `about` | What the page shows. `about` can be left out. |
| `preview` | A picture, best about 640 x 375. It can be left out, and a wallpaper then shows itself. |
| `url` | The direct link to the file. It must begin with `https://`. |
| `sha256` | Can be left out. When it is there, a file with another checksum is refused. |

## The files

- **`idle`**: an MP4 with H.264 video. 1024 x 600 is enough for most units. Up to 600 MB.
- **`wallpaper`**: a JPG or PNG up to 15 MB, best 1280 x 750 or a little larger. It is darkened behind words.
- **`app`**: an APK, not a bundle such as XAPK or APKM. Android's installer asks once more. Up to 300 MB.
- **`icons`**: up to 150 MB, one of these two:
  - The APK of an icon pack for Android launchers. It is only read, not installed. It must hold its icon list (`appfilter.xml`).
  - A ZIP of pictures, each named after the app it is for, such as `com.waze.png`. The shortcuts of Bluetooth+ are `do-favorites`, `do-all`, `do-drive`, `do-map`, `do-home`, `do-work`, `do-keypad`, `do-night`, `do-video`, `do-watch` and `do-wifi`.
