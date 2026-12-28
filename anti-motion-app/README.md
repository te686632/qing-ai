# 防晕车 Anti-Motion

坐车看手机时，屏幕四边标记随车辆加速度反向移动，缓解晕车。基于 iOS「车辆运动提示」原理。

## 功能
- 小花 / 小蓝点 / 小绿点 / 粉点四种样式
- 下拉快捷设置开关（Quick Settings Tile）
- 打开自动检查更新，弹窗下载新版
- 反馈（文字+截图）与查看回复
- 打赏页：支付宝打赏码图，可保存到相册扫码

## 说明
- 版本 2.0（versionCode 11），包名 com.qing.antimotion
- 源码中的 BACKEND 为占位地址，自行部署反馈/更新服务后替换
- 更新检查：查本目录 version.json（GitHub 国内镜像 gh-proxy 等逐个试），APK 以 fang-yun-che.apk.b64 存放，App 下载后自动解码安装
- 打赏图以 src/donate.jpg.b64 存放，构建前解码为 src/donate.jpg
- 非医疗器械，仅辅助缓解乘车不适，驾驶员请勿使用

作者：Qing（GitHub te686632）
