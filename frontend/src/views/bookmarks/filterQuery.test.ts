import { describe, expect, it } from 'vitest'
import { buildBookmarkFilterQuery } from './filterQuery'

describe('buildBookmarkFilterQuery', () => {
  it('maps visibility, validity and secret filters to API query values', () => {
    expect(buildBookmarkFilterQuery('public')).toEqual({ isPublic: 1, isValid: undefined, isSecret: undefined })
    expect(buildBookmarkFilterQuery('private')).toEqual({ isPublic: 0, isValid: undefined, isSecret: undefined })
    expect(buildBookmarkFilterQuery('invalid')).toEqual({ isPublic: undefined, isValid: 0, isSecret: undefined })
    expect(buildBookmarkFilterQuery('secret')).toEqual({ isPublic: undefined, isValid: undefined, isSecret: 1 })
    expect(buildBookmarkFilterQuery('all')).toEqual({ isPublic: undefined, isValid: undefined, isSecret: undefined })
  })
})
