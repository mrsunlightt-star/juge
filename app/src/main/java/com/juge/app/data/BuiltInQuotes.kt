package com.juge.app.data

/**
 * 一条内置金句：正文、出处与目标分类名。
 *
 * 只描述「随应用内置的种子内容」，怎么落库（排序、去重、事务）由
 * [DbHelper] 负责；这样文案和数据库迁移可以分开审。
 */
internal data class BuiltInQuote(
    val content: String,
    val source: String,
    val category: String,
)

/**
 * 应用内置金句（v12 起）。
 *
 * 除了建库时的三条老种子（刘慈欣《三体》、卞之琳《断章》、英文示例句），
 * 这批句子在全新安装与老版本升级时各写入一次，作为文库的默认内容展示给用户。
 *
 * 分类沿用内置的三个目录，不新增分类条：
 * - 文学：加缪《鼠疫》、马尔克斯《百年孤独》、安三山《我的母亲》、《炒色王求法文》
 * - 诗歌：余秀华
 * - 激励：史铁生《病隙碎笔》
 *
 * 列表顺序即写入后的展示顺序：第一条排在最顶。
 */
internal object BuiltInQuotes {
    val quotes: List<BuiltInQuote> = listOf(
        BuiltInQuote(
            content = "要了解一个城市，比较方便的途径不外乎打听：那里的人们怎么干活，怎么相爱，又怎么死去。",
            source = "阿尔贝·加缪《鼠疫》",
            category = "文学",
        ),
        BuiltInQuote(
            content = "过去都是假的，回忆是一条没有归途的路，以往的一切春天都无法复原，即使最狂热，最坚贞的爱情，归根结底也不过是一种瞬息即逝的现实，唯有孤独永恒。",
            source = "马尔克斯《百年孤独》",
            category = "文学",
        ),
        BuiltInQuote(
            content = "死亡是一枚沉重而干净的果实，我们吃下去，医治太多活着的病症。",
            source = "余秀华",
            category = "诗歌",
        ),
        BuiltInQuote(
            content = "且视他人之疑目，如盏盏鬼火，大胆地去走自己的夜路。",
            source = "史铁生《病隙碎笔》",
            category = "激励",
        ),
        BuiltInQuote(
            content = "我已经当了爸爸，也已经当了爷爷，但我已经30多年没叫过妈妈了。我想着，等哪天我扛不动水泥了，就回村里挨着那堆土躺下，没准那时候我再叫妈妈，她就能听见了。",
            source = "安三山《我的母亲》",
            category = "文学",
        ),
        BuiltInQuote(
            content = "由爱故生忧，由爱故生怖。若离于爱者，无忧亦无怖。",
            source = "《炒色王求法文》",
            category = "文学",
        ),
    )
}
