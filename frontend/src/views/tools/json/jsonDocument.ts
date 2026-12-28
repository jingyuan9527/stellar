export interface JsonTypeCount {
  type: JsonValueType
  count: number
  percent: number
}

export interface JsonSummary {
  bytes: number
  lines: number
  topLevelFields: number
  maxDepth: number
  arrayElements: number
  valueCount: number
  typeCounts: JsonTypeCount[]
}

export interface JsonHistoryEntry {
  id: string
  name: string
  content: string
  bytes: number
  createdAt: number
}

type JsonValueType = 'string' | 'number' | 'boolean' | 'null' | 'array' | 'object'

const JSON_TYPE_ORDER: JsonValueType[] = ['string', 'number', 'boolean', 'null', 'array', 'object']

export function summarizeJson(value: unknown): Omit<JsonSummary, 'lines'> {
  const counts = new Map<JsonValueType, number>()
  let maxDepth = 0
  let arrayElements = 0
  let valueCount = 0

  function walk(current: unknown, depth: number) {
    maxDepth = Math.max(maxDepth, depth)
    valueCount += 1

    if (current === null) {
      counts.set('null', (counts.get('null') ?? 0) + 1)
      return
    }

    if (Array.isArray(current)) {
      counts.set('array', (counts.get('array') ?? 0) + 1)
      arrayElements += current.length
      current.forEach((item) => walk(item, depth + 1))
      return
    }

    if (typeof current === 'object') {
      counts.set('object', (counts.get('object') ?? 0) + 1)
      Object.values(current).forEach((item) => walk(item, depth + 1))
      return
    }

    counts.set(typeof current as JsonValueType, (counts.get(typeof current as JsonValueType) ?? 0) + 1)
  }

  walk(value, 0)

  const largestCount = Math.max(...counts.values(), 1)
  const typeCounts = JSON_TYPE_ORDER
    .map((type) => {
      const count = counts.get(type) ?? 0
      return {
        type,
        count,
        percent: Math.round((count / largestCount) * 100),
      }
    })
    .filter((item) => item.count > 0)

  return {
    bytes: new Blob([JSON.stringify(value)]).size,
    topLevelFields: value !== null && typeof value === 'object' && !Array.isArray(value)
      ? Object.keys(value).length
      : Array.isArray(value)
        ? value.length
        : 0,
    maxDepth,
    arrayElements,
    valueCount,
    typeCounts,
  }
}

export function countJsonLines(text: string): number {
  if (!text) return 0
  return text.split(/\r\n|\r|\n/).length
}
