export interface BookmarkFilterQuery {
  isPublic?: number
  isValid?: number
  isSecret?: number
}

export function buildBookmarkFilterQuery(filter: string): BookmarkFilterQuery {
  return {
    isPublic: filter === 'public' ? 1 : filter === 'private' ? 0 : undefined,
    isValid: filter === 'valid' ? 1 : filter === 'invalid' ? 0 : undefined,
    isSecret: filter === 'secret' ? 1 : undefined,
  }
}
