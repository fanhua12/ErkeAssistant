# 盗梦空间（ErkeAssistant）

安工大第二课堂的安卓客户端，直连 i到梦空间 服务器，解决官方 App 没提醒、活动难找、抢名额靠运气的问题。

## 功能

- 活动广场：按状态分组、搜索高亮、报名开始精确到秒的倒计时
- 报名提醒：一次性系统闹钟，到点响，不轮询不轰炸
- 我的活动：已报名 / 已完成两栏，支持手动标记完成，按学年自动归档
- 活动详情：字段和官方对齐，QQ 群号一键复制，活动时间冲突检测
- 学分统计、深色模式

## 说明

- 纯个人学习项目，非官方应用，与到梦空间及学校无任何关系
- 没有自动抢票，所有报名都是手动点的，别拿去干违反校规的事
- 安装包在 Releases 里，用 Android Studio 打开本目录可自行编译
- 数据只存在你自己手机本地，登录凭据不经过任何第三方服务器

## 协议与致谢

网络协议部分（AES 加密、sign_token 签名等实现）参考了 [LinXiaoAn7/dream-monitor](https://github.com/LinXiaoAn7/dream-monitor)，该项目以 MIT 许可证开源：

```
MIT License

Copyright (c) 2026 LinXiaoAn

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
