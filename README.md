# LibreTV Android 客户端

把自建 LibreTV（Docker 部署）封装成 Android App，同时出「手机版」和「电视版」。

## 功能

- 默认服务器地址 `http://nas.dangruo.com:18080`，App 内右上角齿轮可随时改地址 / 改密码
- **免密码进入**：App 读取保存的密码后静默调用 LibreTV 的 `/api/auth` 完成登录，正常使用不弹密码框
- 全屏横屏播放（视频自定义视图接管），返回键先退全屏再退网页，双击返回退出
- Cookie / localStorage 持久化，登录态不丢
- **版本更新入口**：设置页「检查更新」；启动时每天自动检查一次 `update.json`
- 电视版额外：Leanback 启动入口 + 320x180 banner、强制横屏沉浸、遥控 MENU/SETTINGS/INFO 键唤起设置、网页焦点高亮描边

## 编译

GitHub Actions 自动出包（`.github/workflows/build.yml`，push 到 main 或手动 workflow_dispatch），产物：

- `LibreTV-phone-vN.apk`（applicationId `com.dangruo.libretv`）
- `LibreTV-tv-vN.apk`（applicationId `com.dangruo.libretv.tv`，可与手机版共存）

本地编译需要 JDK 17 + Android SDK 34：`gradle :app:assemblePhoneDebug :app:assembleTvDebug`

## 说明

- 走 WebView 壳，HLS 播放依赖系统 WebView / 解码器。若某台老盒子播放黑屏，可改用外部播放器方案（后续版本）。
- 明文 HTTP 已通过 `network_security_config` + `usesCleartextTraffic` 放行。
- 电视版输入文字不便，服务器地址与密码建议首次在手机版设好后再装电视版（或遥控 MENU 键进设置）。
