<script setup lang="ts">
import { computed } from 'vue'
import type { Bookmark } from '@/types/api'
import { hostnameOf, useBookmarkFavicon } from '@/utils/bookmarkFavicon'
import { cn } from '@/lib/utils'

const props = withDefaults(
  defineProps<{
    bookmark: Bookmark
    asLink?: boolean
    class?: string
  }>(),
  { asLink: false, class: '' },
)

const { faviconUrl, onFaviconError } = useBookmarkFavicon()
const title = computed(() => props.bookmark.title || props.bookmark.url)
const domain = computed(() => hostnameOf(props.bookmark.url).replace(/^www\./, '') || props.bookmark.url)
const linkAttrs = {
  href: props.bookmark.url,
  target: '_blank',
  rel: 'noopener noreferrer',
}
</script>

<template>
  <component
    :is="asLink ? 'a' : 'article'"
    v-bind="asLink ? { href: bookmark.url, target: '_blank', rel: 'noopener noreferrer' } : {}"
    :class="cn(
      'group flex h-[164px] min-w-0 flex-col gap-2.5 rounded-lg border border-solid border-border bg-card p-4 text-inherit no-underline shadow-none transition-colors duration-ui focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring',
      asLink && 'hover:border-primary/40',
      props.class,
    )"
  >
    <div class="flex min-w-0 items-center gap-2.5">
      <slot name="leading" />
      <slot name="icon">
        <img
          v-if="faviconUrl(bookmark.url)"
          :src="faviconUrl(bookmark.url)"
          class="size-7 shrink-0 rounded-sm"
          alt=""
          @error="onFaviconError(bookmark.url)"
        />
        <span
          v-else
          class="flex size-7 shrink-0 items-center justify-center rounded-sm bg-secondary text-xs font-semibold text-muted-foreground"
          aria-hidden="true"
        >
          {{ title.slice(0, 1) }}
        </span>
      </slot>
      <span class="min-w-0 flex-1">
        <component
          :is="asLink ? 'span' : 'a'"
          v-bind="asLink ? {} : linkAttrs"
          class="block max-w-full truncate overflow-hidden text-sm font-semibold text-foreground no-underline group-hover:text-primary focus-visible:underline"
        >
          {{ title }}
        </component>
        <span class="mt-0.5 block truncate font-mono text-[10px] text-muted-foreground">{{ domain }}</span>
      </span>
      <slot name="badge" />
    </div>

    <slot name="summary">
      <p class="m-0 line-clamp-2 min-h-9 text-xs leading-[1.65] text-muted-foreground">
        {{ bookmark.summary || '暂无简介' }}
      </p>
    </slot>

    <div class="mt-auto flex min-w-0 items-center gap-2">
      <div class="flex min-w-0 flex-1 items-center gap-2">
        <slot name="meta" />
      </div>
      <div class="flex shrink-0 items-center gap-0.5">
        <slot name="actions" />
      </div>
    </div>
  </component>
</template>
