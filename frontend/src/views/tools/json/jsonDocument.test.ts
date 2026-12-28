import { describe, expect, it } from 'vitest'
import { countJsonLines, summarizeJson } from './jsonDocument'

describe('summarizeJson', () => {
  it('counts document structure and value types', () => {
    const result = summarizeJson({
      app: 'Stellar',
      enabled: true,
      count: 42,
      empty: null,
      tags: ['dev', 'ops'],
    })

    expect(result).toMatchObject({
      topLevelFields: 5,
      maxDepth: 2,
      arrayElements: 2,
      valueCount: 8,
    })
    expect(result.typeCounts).toEqual([
      { type: 'string', count: 3, percent: 100 },
      { type: 'number', count: 1, percent: 33 },
      { type: 'boolean', count: 1, percent: 33 },
      { type: 'null', count: 1, percent: 33 },
      { type: 'array', count: 1, percent: 33 },
      { type: 'object', count: 1, percent: 33 },
    ])
  })

  it('supports primitive roots and changes the maximum bar width by type', () => {
    const result = summarizeJson({ first: 'one', second: 'two', third: 3 })
    expect(result).toMatchObject({ topLevelFields: 3, maxDepth: 1, valueCount: 4 })
    expect(result.typeCounts.slice(0, 2)).toEqual([
      { type: 'string', count: 2, percent: 100 },
      { type: 'number', count: 1, percent: 50 },
    ])

    expect(summarizeJson(null)).toMatchObject({
      topLevelFields: 0,
      maxDepth: 0,
      valueCount: 1,
    })
  })
})

describe('countJsonLines', () => {
  it('counts LF, CRLF and an empty document', () => {
    expect(countJsonLines('')).toBe(0)
    expect(countJsonLines('{\n  "a": 1\n}')).toBe(3)
    expect(countJsonLines('{\r\n  "a": 1\r\n}')).toBe(3)
  })
})
