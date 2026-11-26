# 藤记（TengJi）

离线 Android 读书录音与笔记 App。

## 内容

- `android/`：Jetpack Compose 原生工程（Kotlin / Material 3）
- `index.html`：交互原型
- `logo*.svg`、`app-icon-preview.png`：应用图标设计稿
- `apk/TengJi-2.0.0-release.apk`：正式版安装包（已签名）

## 构建

```bash
cd android
./gradlew assembleDebug
```

正式版签名凭据不随仓库提交。需要构建签名 release 时，在本机设置
`RELEASE_STORE_FILE` / `RELEASE_STORE_PASSWORD` / `RELEASE_KEY_ALIAS` /
`RELEASE_KEY_PASSWORD`（环境变量或 `gradle.properties`），并提供自己的 keystore。
