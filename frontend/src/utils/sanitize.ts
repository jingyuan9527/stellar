/**
 * 富文本白名单 sanitize：用于 v-html 注入外部内容（如 profile.about）前的净化。
 * 不引入 DOMPurify 依赖，基于 DOMParser 实现：
 * - 移除 script/style/iframe 等危险标签及全部子树
 * - 剥离所有 on* 事件属性
 * - href/src 仅放行 http(s)/mailto/相对路径与锚点
 * 注意：这是安全底线实现；若未来富文本能力扩张（如允许 video），应评估引入 DOMPurify。
 */

const ALLOWED_TAGS = new Set([
  'p', 'br', 'hr', 'strong', 'b', 'em', 'i', 'u', 's', 'code', 'pre',
  'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'blockquote', 'ul', 'ol', 'li',
  'a', 'img', 'table', 'thead', 'tbody', 'tr', 'th', 'td', 'span', 'div', 'sup', 'sub',
])

const STRIP_TAGS = new Set(['script', 'style', 'iframe', 'object', 'embed', 'link', 'meta', 'form'])

const SAFE_URL = /^(https?:|mailto:|\/|#)/i

export function sanitizeHtml(dirty: string): string {
  const doc = new DOMParser().parseFromString(dirty, 'text/html')

  for (const el of [...doc.body.querySelectorAll([...STRIP_TAGS].join(','))]) {
    el.remove()
  }

  for (const el of [...doc.body.querySelectorAll('*')]) {
    if (!ALLOWED_TAGS.has(el.tagName.toLowerCase())) {
      el.replaceWith(...el.childNodes)
      continue
    }
    for (const attr of [...el.attributes]) {
      const name = attr.name.toLowerCase()
      if (name.startsWith('on')) {
        el.removeAttribute(attr.name)
        continue
      }
      if ((name === 'href' || name === 'src') && !SAFE_URL.test(attr.value.trim())) {
        el.removeAttribute(attr.name)
      }
    }
    // 外链统一新窗口 + noopener，防钓鱼与 tab-nabbing
    if (el.tagName === 'A') {
      el.setAttribute('target', '_blank')
      el.setAttribute('rel', 'noopener noreferrer nofollow')
    }
  }

  return doc.body.innerHTML
}
