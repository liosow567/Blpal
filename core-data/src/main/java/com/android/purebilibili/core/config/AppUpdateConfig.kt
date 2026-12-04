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

    // 你的更新说明页（GitHub Pages，仓库 Public 后启用 Pages 即可访问）。
    // 若尚未启用 Pages，界面会自动隐藏该入口。
    const val UPDATE_INFO_PAGE_URL = "https://liosow567.github.io/Blpal/"

    // 允许的下载来源域名前缀（用于镜像白名单判断）
    const val RELEASE_DOWNLOAD_PREFIX = REPOSITORY_URL + "/releases/download/"
}
