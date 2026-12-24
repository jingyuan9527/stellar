import { beforeEach, describe, expect, it } from 'vitest'
import { feedback, feedbackItems } from './feedback'

describe('feedback store', () => {
  beforeEach(() => feedback.clear())

  it('merges identical messages into one visible notice', () => {
    feedback.error('网络异常')
    feedback.error('网络异常')
    expect(feedbackItems.value).toHaveLength(1)
    expect(feedbackItems.value[0].count).toBe(2)
  })

  it('removes a notice by id', () => {
    const id = feedback.success('已保存')
    feedback.remove(id)
    expect(feedbackItems.value).toHaveLength(0)
  })

  it('keeps different messages separate', () => {
    feedback.success('已保存')
    feedback.warning('请先选择')
    expect(feedbackItems.value.map((item) => item.kind)).toEqual(['success', 'warning'])
  })
})
