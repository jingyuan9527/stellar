package com.stellar.bookmark.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.List;

/**
 * 浏览器书签 HTML（Netscape Bookmark File Format）解析器。
 * <p>递归遍历 {@code <DL><DT>}，提取 {@code <A HREF="url" TAGS="...">title</A>} 的 url/标题/标签，
 * 文件夹（{@code <H3>}）映射为分类名（递归子 {@code <DL>} 时透传 folder 名）。
 */
public class BookmarkHtmlImporter {

    public static class Parsed {
        public String url;
        public String title;
        public String folder;
        public String tags;
    }

    public static List<Parsed> parse(String html) {
        List<Parsed> result = new ArrayList<>();
        Document doc = Jsoup.parse(html);
        Element root = doc.selectFirst("dl");
        if (root == null) {
            root = doc.body();
        }
        parseContainer(root, null, result);
        return result;
    }

    private static void parseContainer(Element container, String folder, List<Parsed> out) {
        Elements dts = container.select("> dt");
        for (Element dt : dts) {
            Element a = dt.selectFirst("a");
            if (a != null) {
                Parsed p = new Parsed();
                p.url = a.attr("href");
                p.title = a.text();
                p.tags = a.attr("tags");
                p.folder = folder;
                out.add(p);
            } else {
                Element h3 = dt.selectFirst("h3");
                Element dl = dt.selectFirst("dl");
                if (h3 != null && dl != null) {
                    parseContainer(dl, h3.text().trim(), out);
                }
            }
        }
    }
}
