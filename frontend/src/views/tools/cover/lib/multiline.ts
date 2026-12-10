/**
 * 封面文本的换行规范化：预览测量与最终渲染必须基于同一份字符串，
 * 否则字号自适应算出的结果与实际画面会有偏差。
 *
 * - 统一 CRLF/CR 为 LF，避免粘贴 Windows 换行时被渲染成异形空白；
 * - 只裁掉尾部空白（含末尾换行），否则末尾多按一次回车会凭空多出一行、把整体顶偏；
 * - 开头空白与中间换行原样保留，用户描述的换行位置才能准确落地。
 */
export function normalizeCoverText(raw: string, placeholder: string): string {
  if (!raw.trim()) return placeholder
  return raw.replace(/\r\n?/g, '\n').replace(/[ \t]+$/gm, '').replace(/\n+$/, '')
}