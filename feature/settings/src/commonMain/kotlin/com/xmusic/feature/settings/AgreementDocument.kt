package com.xmusic.feature.settings

/**
 * 许可协议单个章节。
 */
data class AgreementSection(
    val title: String,
    val items: List<String>
)

/**
 * 用户许可协议与免责声明（v1.0）。
 *
 * 文案与 `docs/COMPLIANCE.md` 第 4 节及 `docs/ui-prototype/index.html` 保持一致。
 */
object AgreementDocument {
    /** 协议版本号，用于判断用户是否已同意当前版本。 */
    const val VERSION: Int = 1

    const val VERSION_NAME: String = "v1.0"

    const val UPDATED_DATE: String = "2026-12-10"

    val tags: List<String> = listOf(
        "空壳播放器",
        "无内置音源",
        "用户 24 小时内清除",
        "仅限学习交流"
    )

    const val INTRO: String =
        "欢迎使用 XMusic（以下简称“本软件”）。本软件是开源、免费、非商业的个人学习交流工具。" +
            "请在使用前完整阅读并理解以下条款；点击“同意并继续”即表示您已阅读并同意本协议，如不同意，请退出并停止使用本软件。"

    val sections: List<AgreementSection> = listOf(
        AgreementSection(
            title = "一、软件性质与能力边界",
            items = listOf(
                "XMusic 是开源、免费、非商业的个人学习交流工具，采用“空壳播放器”模式。",
                "本软件不内置、不提供、不存储、不分发任何音频内容或音源接口。",
                "音频解析能力来自您自行导入的第三方 JS 脚本；本软件仅提供脚本沙箱与本地播放能力。",
                "本软件与任何音乐平台均无关联，未获得任何平台的授权或认可。"
            )
        ),
        AgreementSection(
            title = "二、数据来源与合法性",
            items = listOf(
                "歌单、排行榜、搜索、歌词等元数据来自公开接口，仅用于展示与检索。",
                "实际播放地址由第三方脚本返回，其合法性、可用性与安全性由脚本提供者及使用者自行负责。",
                "您应确保导入的脚本及使用行为符合所在地法律法规和平台服务条款。"
            )
        ),
        AgreementSection(
            title = "三、版权保护与 24 小时清除义务",
            items = listOf(
                "本软件不支持也不鼓励任何侵犯版权的内容获取、下载、保存或传播行为。",
                "通过本软件播放产生的临时音频缓存可能涉及版权数据，使用者务必在 24 小时内清除。",
                "您可以在“设置 → 本地音频缓存”中随时手动清空全部缓存；本软件不提供下载或导出功能。",
                "请勿使用本软件下载、复制或向他人传播未经授权的内容。"
            )
        ),
        AgreementSection(
            title = "四、使用限制",
            items = listOf(
                "仅限个人学习、研究与技术交流，禁止任何形式的商业使用。",
                "禁止绕过付费、批量抓取、传播盗版或其他违法、侵权用途。",
                "因违反上述限制产生的全部责任由使用者自行承担。"
            )
        ),
        AgreementSection(
            title = "五、免责声明",
            items = listOf(
                "本软件按“现状”提供，不对可用性、稳定性、适用性作出任何明示或暗示担保。",
                "因使用本软件或第三方脚本导致的直接或间接损失、纠纷或法律责任，作者与贡献者不承担责任。",
                "权利人如认为相关内容侵权，可通过仓库 Issue 联系，我们将及时处理。"
            )
        ),
        AgreementSection(
            title = "六、隐私与本地数据",
            items = listOf(
                "本软件不收集、不上传您的个人信息；偏好、收藏、试听记录与播放进度默认仅保存在本地。",
                "WebDAV 同步由您自行配置，数据直接传输至您指定的服务器。",
                "卸载应用或清除应用数据后，本地数据将被删除且无法恢复。"
            )
        ),
        AgreementSection(
            title = "七、协议更新",
            items = listOf(
                "我们可能根据法律法规或产品变化更新本协议，并在应用内展示更新内容。",
                "更新后继续使用本软件，即视为您接受更新后的协议；如不同意，请停止使用并退出应用。"
            )
        )
    )
}
