# 防晕车 Anti-Motion

坐车看手机时，屏幕四边标记随车辆加速度反向移动，缓解晕车。基于 iOS「车辆运动提示」原理。

## 功能
- 小花 / 小蓝点 / 小绿点 / 粉点四种样式
- 下拉快捷设置开关（Quick Settings Tile）
- 打开自动检查更新，弹窗下载新版
- 反馈（文字+截图）与查看回复
- 打赏入口（暂未开放）

## 说明
- 版本 1.7（versionCode 8），包名 com.qing.antimotion
- 源码中的 BACKEND 为占位地址，自行部署反馈/更新服务后替换
- 更新接口：GET /antimotion/version 返回 {versionCode, versionName, notes, download_url}
- 非医疗器械，仅辅助缓解乘车不适，驾驶员请勿使用

作者：Qing（GitHub te686632）
