package com.android.purebilibili.core.config

/**
 * 应用更新与外链的统一配置中心。
 *
 * 想换成你自己的更新链接，只需要修改本文件顶部的常量；
 * 所有检查更新、下载、关于页外链都会读取这里的值。
 */
object AppUpdateConfig {
    // ====== 你自己的仓库 / 更新页 ======
    // GitHub 仓库主页（用户协议、关于、赞助等外链都会用它）
    const val REPOSITORY_URL = "https://github.com/liosow567/Blpal"

    // 更新检查接口：指向你的 GitHub Releases API。
    // 仓库设为 Public 后即可匿名访问；设为 Private 则需要 token，检查更新会提示"已是最新"。
    const val RELEASES_API = "https://api.github.com/repos/liosow567/Blpal/releases"

    // Releases 下载页（检查到新版本但无匹配安装包时的兜底跳转）
    const val RELEASES_PAGE_URL = REPOSITORY_URL + "/releases"

    // 最新稳定版下载直链（GitHub 自动跳转最新 Release）
    const val LATEST_DOWNLOAD_URL = REPOSITORY_URL + "/releases/latest"

    // 测试版 / 全部版本下载页
    const val TEST_DOWNLOAD_URL = REPOSITORY_URL + "/releases"

    // 反馈 / Issue 页
    const val ISSUES_URL = REPOSITORY_URL + "/issues"

    // 静态更新清单（绕开 GitHub Releases API 的匿名 403 限流）。
    // 检查更新时优先用 GitHub API；API 失败或仓库没有 Release 时回退读取本清单。
    // 清单托管在 GitHub Pages，与下载页同一站点，国内可直连。
    const val UPDATE_MANIFEST_URL = "https://liosow567.github.io/Blpal/update.json"

    // 中文更新与下载页（应用内「检查更新 → 前往发布页」会打开它）。
    // 默认使用 GitHub Pages：仓库 Public 后在 Settings → Pages 选择 /docs-update 目录即可访问。
    // 【部署到国内】把 docs-update/ 整个目录上传到任意国内静态托管（Gitee Pages /
    // 腾讯云 CloudBase / 又拍云 / 七牛云等），把下面的网址替换成你拿到的国内地址，
    // 重新编译即可。这样国内用户点开即为高速中文下载页。
    const val UPDATE_INFO_PAGE_URL = "https://liosow567.github.io/Blpal/"

    // 允许的下载来源域名前缀（用于镜像白名单判断）
    const val RELEASE_DOWNLOAD_PREFIX = REPOSITORY_URL + "/releases/download/"
}
