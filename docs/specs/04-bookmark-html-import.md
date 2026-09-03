# 04 书签：浏览器书签 HTML 导入

> 状态：已实现 / 2026-09-03 / 关联：`bookmark/service/BookmarkService.java`(createBatch)、`BookmarkHtmlImporter.java`、`BookmarkController.java` / 待 `mvn compile` + `pnpm build` 验证
> 方向：深化已有模块

## 背景
用户要浏览器书签 HTML 一键迁移。批量新增管线成熟（createBatch：解析→规范化→查重→落库→异步后置标题/健康检测/AI 简介）。仅需新增 HTML 解析与上传入口。

## 决策（已实现）
- 新增 `BookmarkHtmlImporter`（jsoup）：递归 `<DL><DT>`，提取 `<A HREF TAGS>` 的 url/title/tags，文件夹（`<H3>`）映射为分类名。
- `BookmarkService.importHtml(html, createCategories)`：规范化 + 批次内/DB 去重 + 逐条落库（带标题/分类）+ 复用 `postCreateBatchAsync` 异步后置；上限 `IMPORT_MAX=1000`。
- `BookmarkController.POST /bookmarks/import-html`（MultipartFile + createCategories 开关，`@AdminOnly`）。
- 前端书签管理页工具栏加「导入 HTML」按钮 + 「按文件夹建分类」开关 + 隐藏文件输入。

## 影响
- 新增解析器 1 个；service/controller 各加 1 方法；前端加导入入口。复用现有批量管线与 jsoup。

## 开放问题（已按默认决策，2026-09-03）
- 文件夹是否建分类：提供开关，默认不建（避免误建大量分类）；开启时文件夹名映射为书签分类（已存在则复用）。
- 超大导入：上限 1000，超出直接拒绝（护住异步后置耗时与 AI 额度）；不单独做异步进度（落库即返回，后置异步跑）。

## 实现记录（2026-09-03）
- `bookmark/service/BookmarkHtmlImporter.java`：Netscape Bookmark File Format 解析器。
- `BookmarkService.importHtml` + `resolveCategory`（文件夹→分类，复用 createCategory）。
- `BookmarkController.importHtml`：`consumes = MULTIPART_FORM_DATA`，`@RequestParam("file")`。
- 前端 `api/bookmarks.ts` 加 `importBookmarksHtml`；`views/bookmarks/index.vue` 工具栏加导入按钮/开关/隐藏 input + `onImportBookmarks`。
- 解析容错：URL 规范化失败的书签记入失败明细；HTML 文件夹层级通过递归透传 folder。
