package com.swiftwords.app;

/** 全局版本与开源仓库信息，避免多处硬编码不一致。 */
public final class AppInfo {
    private AppInfo() {
    }

    public static final String VERSION = "2.6.4";
    public static final int VERSION_CODE = 22;

    public static final String REPO_OWNER = "The-nana";
    public static final String REPO_NAME = "swiftwords";
    public static final String REPO_URL = "https://github.com/" + REPO_OWNER + "/" + REPO_NAME;
    public static final String RELEASES_URL = REPO_URL + "/releases";
    public static final String API_LATEST = "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";

    public static final String DESCRIPTION =
            "速记单词是一款离线优先的英语单词记忆工具：内置 8749 条高中必背词及变形词，"
                    + "支持原形辨析、变形辨析、中译英、权重抽题、艾宾浩斯历史复习、词库编辑与导入导出；"
                    + "可自定义停留超时加权与语速、控制输入法自动弹出，导出错题本 Excel，"
                    + "支持旋转续答、已答题目回看、隐藏词多选批量操作、同族衍生词推荐与中文近义判题；"
                    + "优化原形预留排版与离线语音（防拼读、去电音、真变调），并新增免安装电脑便携版，作者 The_Nana。";

    public static final String AUTHOR = "The_Nana";
}
