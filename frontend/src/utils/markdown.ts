/**
 * Markdown 渲染唯一入口：markdown-it（html=false，linkify）+ 白名单 sanitize 双保险。
 * 所有 v-html 注入的 Markdown 内容必须经此函数，禁止页面自建 MarkdownIt 实例
 * 或绕过 sanitize 直接 render（见 frontend-standards 第八/十节）。
 */
import MarkdownIt from 'markdown-it'
import { sanitizeHtml } from './sanitize'

const markdown = new MarkdownIt({ html: false, linkify: true })

export function renderMarkdown(content: string): string {
  return sanitizeHtml(markdown.render(content || ''))
}
