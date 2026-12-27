# Grim-Store: presets for Bluetooth+

Bluetooth+ shows what [presets.json](presets.json) lists under **Setup > Look > Grim-Store**: looks, clocks, wallpapers, icon packs, idle videos, start sounds and apps. Looks, clocks and start sounds need 0.46 or newer. Older versions leave them out. It only downloads and changes something after a yes on the unit.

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
| `type` | `look`, `clock`, `wallpaper`, `icons`, `idle`, `sound` or `app` |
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
  - A ZIP of pictures, each named after the app it is for, such as `com.waze.png`. The shortcuts of Bluetooth+ are `do-favorites`, `do-all`, `do-drive`, `do-map`, `do-home`, `do-work`, `do-keypad`, `do-night`, `do-video`, `do-watch`, `do-wifi`, `do-store` and `do-guest`.
- **`sound`**: an MP3 or M4A for the start of the car, up to 20 MB. It ends after 15 seconds with a soft fade.
- **`clock`**: a small JSON file, described below. Up to 32 KB.

For an app, the store looks whether the APK is made for the unit's processor. Many units, such as those with the T3, need `armeabi-v7a`.

## A look

A look has no file and no `url`. It names other items of this list by their `id` in `parts`, and can bring its own colors. `background`, `panel` and `raised` can be left out.

```json
{
  "id": "my-look",
  "type": "look",
  "name": "My look",
  "preview": "https://example.com/my-look.jpg",
  "parts": ["wallpaper-neon", "clock-neon", "sound-power"],
  "colors": { "accent": "#FF5FA8", "background": "#120B1E" }
}
```

## Make a clock

The easiest way is to copy one from [files](files), such as [clock-ring.json](files/clock-ring.json), and change it. A clock has a `name`, a `size` (width and height in units of your choice) and up to 60 `layers`, drawn one over the other. Places are measured from the middle: `x` to the right, `y` down. When it is less than 1.5 times as wide as high, the date stands beside it, otherwise under it.

| `draw` | What it is | Parts |
| --- | --- | --- |
| `text` | Words or the time | `show`: `time`, `hour`, `minute`, `weekday` or `date`, or your own `words`; `size`, `font`, `align`, `most` (the greatest width) |
| `hand` | A hand of the clock | `of`: `hour` or `minute`; `r` (length), `back`, `start`, `line`, `shape`: `point` |
| `ticks` | Marks around | `count`, `r`, `in`, `line`, `skip`, `until`: `hour`, `minute` or `day` |
| `numbers` | 1 to 12 around | `kind`: `hours`, `minutes` or `roman`; `r`, `size`, `font`, `every` |
| `arc` | A ring or a part of it | `r`, `line`, `from`, `to`: 0 to 1, or `hour`, `minute` or `day` |
| `circle`, `box` | Shapes | `r`, or `w`, `h` and `corner`; `color2` for a second color below; `line` for only the outline |
| `line` | A line | `x`, `y`, `x2`, `y2`, `line`, `part`: `hour`, `minute` or `day` |

- **Colors**: `#RRGGBB`, `#AARRGGBB`, or `accent`, `text` and `soft` for the colors of the app.
- **Fonts**: `thin`, `light`, `narrow`, `black`, `serif` or `mono`. Without one, the app's usual font.
- **`"glow": true`** puts a light around text, hands, arcs and lines.
- The clock is drawn again once a minute, so there is no hand for seconds.
