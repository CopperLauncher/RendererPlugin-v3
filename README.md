# RendererPlugin V3

A **renderer plugin** template for Minecraft: Java Edition launchers on Android.
One APK can contain **many renderers**: drop their files into [`renderers/`](./renderers) and build.

## Launcher support

| Launcher reads | What it shows |
|---|---|
| `fclPlugin_V3` (needs launcher support, see Copper) | Every renderer in the pack |
| `fclPlugin_V2` or the old `fclPlugin` format | Only the default renderer |

A launcher without V3 support cannot list more than one renderer per APK.

## Adding renderers

```text
renderers/
├── mobilegl.apk          # a plugin APK from an upstream release
├── mobileglues.apk
├── krypton.aar           # or an AAR
└── krypton.json          # optional, overrides the defaults
```

1. Copy one `.aar` or `.apk` per renderer into `renderers/`.
2. Commit and push, then download the APK from the **Actions** tab. To build locally run `./gradlew :app:assembleDebug`.

Only the native libraries (and the assets of an AAR) are taken from these files. Java code and Android resources are ignored.

These renderers need no `.json`:

| Library | Source |
|---|---|
| `libMobileGL.so` | [MobileGL](https://github.com/MobileGL-Dev/MobileGL) |
| `libmobileglues.so` | [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues-release) |
| `libng_gl4es.so` | [Krypton Wrapper](https://github.com/MaxJubayerYT/Newer-NGG-FCLRendererPlugin) |

Any other archive with exactly one library (not counting `libc++_shared.so`) is detected too. If there are several, add a `.json` and set `rendererGLPath`.

Check the license of every renderer before you distribute a pack.

## The `.json` file

Every field is optional.

```json
{
  "displayName": "My Renderer",
  "rendererId": "opengles3",
  "rendererGLPath": "**|libmyrenderer.so",
  "rendererEGLPath": "**|libmyrenderer.so",
  "dlopenLibPaths": ["**|libhelper.so"],
  "minMCVer": "1.17",
  "maxMCVer": null,
  "default": true,
  "env": [
    { "type": "NormalEnv", "key": "LIBGL_ES", "value": "3" }
  ]
}
```

| Field | Meaning |
|---|---|
| `displayName` | Name shown in the launcher. Must be unique in the pack |
| `rendererId` | Renderer ID (`POJAV_RENDERER`), default `opengles3` |
| `rendererGLPath` | OpenGL library |
| `rendererEGLPath` | EGL library. Use `libEGL.so` for the system one |
| `dlopenLibPaths` | Extra libraries to load first |
| `minMCVer`, `maxMCVer` | Supported Minecraft versions |
| `default` | The renderer that launchers without V3 support get. Otherwise the first file name |
| `env` | Environment variables. Replaces the built-in list of that renderer |

`**|` means "inside the plugin's native library folder".

A `.json` without an `.aar` or `.apk` also works: put its libraries in `app/src/main/jniLibs/<abi>/`.

### Environment variable types

| `type` | Fields | Behaviour |
|---|---|---|
| `NormalEnv` | `key`, `value` | Always set |
| `SelectableEnv` | `key`, `items` (`defaultValue`, `values`), `check`, `title` | User picks a value. `check`: `true`/`false` is the default of its on/off switch, `null` hides the switch |
| `CustomizableEnv` | `key`, `defaultValue`, `title` | User types a value. Empty means unset |
| `ToggleableEnv` | `key`, `value`, `toggle`, `title` | User turns it on or off |

`title` is `{ "key": "title_something" }`. Add a string with that name to `app/src/main/res/values/strings.xml` and a matching `meta-data` to the manifest.

## Limits

- All renderers share one native library folder. The build stops if two of them ship **different** libraries with the same file name (`libc++_shared.so` is the exception: one copy is kept).
- A renderer without libraries for the device's ABI is not usable on that device.

## Using the DSL in your own project

`settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories {
        maven("https://jitpack.io")
    }
}
```

`build.gradle.kts`:

```kotlin
buildscript {
    dependencies {
        classpath("com.github.CopperLauncher.RendererPlugin-v3:dsl:3.0.0")
    }
}

apply(plugin = "com.launchers_plugin.renderer.dsl")
```

See [app/build.gradle.kts](./app/build.gradle.kts) for how `loadRendererPack` is used. The DSL from V2 (`renderer`, `buildEnvs`, `nativePath`, `legacyManifest`) still works.

## Credits

Based on [RendererPlugin-v2](https://github.com/ZalithLauncher/RendererPlugin-v2).
