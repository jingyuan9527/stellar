<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { uploadFile } from '@/api/file'
import {
  createProfileProject,
  deleteProfileProject,
  getProfile,
  getProfileProjects,
  updateProfile,
  updateProfileProject,
} from '@/api/profile'
import type { Profile, ProfileProject } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { sanitizeHtml } from '@/utils/sanitize'

const router = useRouter()
const saving = ref(false)
const form = ref<Partial<Profile>>({})

function textField(key: 'nickname' | 'title' | 'location' | 'skills' | 'bio' | 'about' | 'links') {
  return computed({
    get: () => form.value[key] ?? '',
    set: (value: string) => {
      form.value = { ...form.value, [key]: value }
    },
  })
}

const nickname = textField('nickname')
const title = textField('title')
const location = textField('location')
const skills = textField('skills')
const bio = textField('bio')
const about = textField('about')
const links = textField('links')
const notice = ref<{ text: string; tone: 'neutral' | 'error' } | null>(null)
let noticeTimer: number | null = null

function showNotice(text: string, tone: 'neutral' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2800)
}

function openAboutPreview() {
  const url = router.resolve('/about').href
  window.open(url, '_blank')
}

const aboutPreview = computed(() => Boolean(form.value.about))

// 预览与公开页同走 sanitize，保证所见即所渲染且无 XSS。
const safeAboutPreview = computed(() => (form.value.about ? sanitizeHtml(form.value.about) : ''))

async function load() {
  try {
    form.value = await getProfile()
  } catch {
    // 请求拦截器负责展示错误。
  }
}

async function handleSave() {
  saving.value = true
  try {
    await updateProfile(form.value)
    showNotice('已保存')
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    saving.value = false
  }
}

const avatarInput = ref<HTMLInputElement | null>(null)
const avatarUploading = ref(false)

async function onAvatarSelected(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  avatarUploading.value = true
  try {
    // 头像在落地页对游客展示，必须保持公开标记。
    form.value.avatar = await uploadFile(file, true, 'profile-avatar')
    showNotice('头像上传成功')
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    avatarUploading.value = false
  }
}

const projects = ref<ProfileProject[]>([])
const projectLoading = ref(false)
const projectError = ref(false)

async function loadProjects() {
  projectLoading.value = true
  try {
    projects.value = await getProfileProjects()
    projectError.value = false
  } catch {
    projectError.value = true
  } finally {
    projectLoading.value = false
  }
}

const showProjectModal = ref(false)
const projectSaving = ref(false)
const projectForm = reactive({
  id: null as number | null,
  name: '',
  siteUrl: '',
  sourceUrl: '',
  description: '',
})
const projectNameError = ref('')
const isEditProject = computed(() => projectForm.id !== null)

function openCreateProject() {
  Object.assign(projectForm, { id: null, name: '', siteUrl: '', sourceUrl: '', description: '' })
  projectNameError.value = ''
  showProjectModal.value = true
}

function openEditProject(row: ProfileProject) {
  Object.assign(projectForm, {
    id: row.id,
    name: row.name,
    siteUrl: row.siteUrl || '',
    sourceUrl: row.sourceUrl || '',
    description: row.description || '',
  })
  projectNameError.value = ''
  showProjectModal.value = true
}

async function handleSaveProject() {
  projectNameError.value = ''
  if (!projectForm.name.trim()) {
    projectNameError.value = '请输入项目名'
    return
  }
  projectSaving.value = true
  const payload = {
    id: projectForm.id ?? undefined,
    name: projectForm.name.trim(),
    siteUrl: projectForm.siteUrl.trim() || null,
    sourceUrl: projectForm.sourceUrl.trim() || null,
    description: projectForm.description.trim() || null,
  }
  try {
    if (isEditProject.value) {
      await updateProfileProject(payload)
      showNotice('已更新')
    } else {
      await createProfileProject(payload)
      showNotice('已新增')
    }
    showProjectModal.value = false
    await loadProjects()
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    projectSaving.value = false
  }
}

const deleteTarget = ref<ProfileProject | null>(null)
const deleting = ref(false)

async function handleDeleteProject() {
  if (!deleteTarget.value) return
  deleting.value = true
  try {
    await deleteProfileProject(deleteTarget.value.id)
    showNotice('删除成功')
    deleteTarget.value = null
    await loadProjects()
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    deleting.value = false
  }
}

onMounted(() => {
  void load()
  void loadProjects()
})
onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="m-0 text-2xl font-semibold text-foreground">个人主页</h1>
        <p class="mb-0 mt-1 text-sm text-muted-foreground">维护公开资料展示与项目履历。</p>
      </div>
      <Button variant="outline" size="sm" @click="openAboutPreview">
        <component :is="iconMap.open" class="size-4" />
        查看公开主页
      </Button>
    </header>

    <div v-if="notice" role="status" class="rounded-md border border-solid px-3 py-2 text-sm" :class="notice.tone === 'error' ? 'border-destructive/30 bg-destructive/10 text-destructive' : 'border-border bg-muted text-foreground'">
      {{ notice.text }}
    </div>

    <section class="rounded-lg border border-solid border-border bg-card p-5 shadow-ui">
      <div class="mb-5">
        <h2 class="m-0 text-base font-semibold text-foreground">公开资料</h2>
        <p class="mb-0 mt-1 text-sm text-muted-foreground">编辑下方内容后保存，公开页将使用最新资料。</p>
      </div>
      <div class="grid gap-x-4 gap-y-4 md:grid-cols-2 xl:grid-cols-3">
        <label class="grid gap-1.5 text-sm font-medium">
          昵称
          <Input v-model="nickname" placeholder="展示昵称" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          头衔
          <Input v-model="title" placeholder="如：全栈开发 / 运维" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          所在地
          <Input v-model="location" placeholder="如：杭州" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium md:col-span-2">
          技能标签
          <Input v-model="skills" placeholder="逗号分隔，如 Java,Vue,运维" />
        </label>
        <div class="grid gap-1.5 md:col-span-2 xl:col-span-3">
          <span class="text-sm font-medium">头像</span>
          <div class="flex flex-wrap items-center gap-3">
            <input ref="avatarInput" class="hidden" type="file" accept="image/*" @change="onAvatarSelected" />
            <Button variant="outline" :disabled="avatarUploading" @click="avatarInput?.click()">{{ avatarUploading ? '上传中...' : '上传头像' }}</Button>
            <img v-if="form.avatar" :src="form.avatar" alt="当前头像" class="size-16 rounded-full border border-solid border-border object-cover" />
          </div>
        </div>
        <label class="grid gap-1.5 text-sm font-medium md:col-span-2 xl:col-span-3">
          一句话简介
          <Textarea v-model="bio" class="min-h-20" placeholder="首页和关于页使用的简介" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium md:col-span-2 xl:col-span-3">
          关于我（富文本 HTML）
          <Textarea v-model="about" class="min-h-36 font-mono text-xs" placeholder="支持 HTML 标签，例如 &lt;p&gt;段落&lt;/p&gt;、&lt;h3&gt;小标题&lt;/h3&gt;。" />
        </label>
        <div v-if="aboutPreview" class="md:col-span-2 xl:col-span-3">
          <p class="mb-2 mt-0 text-xs text-muted-foreground">渲染预览</p>
          <div class="about-preview-body rounded-md border border-solid border-border bg-background p-4 text-sm leading-7 text-foreground" v-html="safeAboutPreview" />
        </div>
        <label class="grid gap-1.5 text-sm font-medium md:col-span-2 xl:col-span-3">
          外链 JSON
          <Textarea v-model="links" class="min-h-24 font-mono text-xs" placeholder='如 {"github":"https://github.com/xxx","email":"x@x.com","site":"https://xxx.com"}' />
        </label>
      </div>
      <div class="mt-5 flex justify-end">
        <Button :disabled="saving" @click="handleSave">{{ saving ? '保存中...' : '保存' }}</Button>
      </div>
    </section>

    <section class="overflow-hidden rounded-lg border border-solid border-border bg-card shadow-ui">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-solid border-border px-5 py-4">
        <div>
          <h2 class="m-0 text-base font-semibold text-foreground">项目展示</h2>
          <p class="mb-0 mt-1 text-sm text-muted-foreground">管理公开页中的作品与链接。</p>
        </div>
        <Button size="sm" @click="openCreateProject"><component :is="iconMap.add" class="size-4" />新增项目</Button>
      </div>
      <ErrorState v-if="projectError" class="m-4" @retry="loadProjects" />
      <div v-else-if="projectLoading" class="space-y-2 p-4" aria-label="正在加载项目">
        <Skeleton v-for="index in 4" :key="index" class="h-10 w-full" />
      </div>
      <Empty v-else-if="!projects.length" class="m-4" title="暂无项目" description="点击右上角新增项目展示作品。" />
      <template v-else>
        <div class="hidden overflow-x-auto md:block">
          <Table>
            <thead>
              <tr class="border-b border-solid border-border text-xs text-muted-foreground">
                <th class="px-4 py-3 font-medium">项目名</th>
                <th class="px-4 py-3 font-medium">线上地址</th>
                <th class="px-4 py-3 font-medium">源码地址</th>
                <th class="px-4 py-3 font-medium">简介</th>
                <th class="px-4 py-3 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="project in projects" :key="project.id" class="border-b border-solid border-border last:border-0">
                <td class="px-4 py-3 font-medium text-foreground">{{ project.name }}</td>
                <td class="max-w-52 truncate px-4 py-3"><a v-if="project.siteUrl" :href="project.siteUrl" target="_blank" rel="noopener noreferrer" class="text-primary hover:underline">{{ project.siteUrl }}</a><span v-else class="text-muted-foreground">-</span></td>
                <td class="max-w-52 truncate px-4 py-3"><a v-if="project.sourceUrl" :href="project.sourceUrl" target="_blank" rel="noopener noreferrer" class="text-primary hover:underline">{{ project.sourceUrl }}</a><span v-else class="text-muted-foreground">-</span></td>
                <td class="max-w-64 truncate px-4 py-3 text-muted-foreground">{{ project.description || '-' }}</td>
                <td class="px-4 py-3">
                  <div class="flex justify-end gap-1">
                    <Button variant="ghost" size="sm" @click="openEditProject(project)">编辑</Button>
                    <Button variant="ghost" size="sm" class="text-destructive hover:text-destructive" @click="deleteTarget = project"><component :is="iconMap.trash" class="size-4" />删除</Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </Table>
        </div>
        <ul class="m-0 list-none divide-y divide-border p-0 md:hidden">
          <li v-for="project in projects" :key="project.id" class="flex flex-col gap-3 p-4">
            <div>
              <p class="m-0 font-medium text-foreground">{{ project.name }}</p>
              <p class="mb-0 mt-1 text-sm text-muted-foreground">{{ project.description || '暂无简介' }}</p>
            </div>
            <div class="flex flex-wrap gap-2">
              <Button variant="outline" size="sm" @click="openEditProject(project)">编辑</Button>
              <Button variant="outline" size="sm" class="text-destructive" @click="deleteTarget = project">删除</Button>
            </div>
          </li>
        </ul>
      </template>
    </section>

    <Dialog v-model:open="showProjectModal" :title="isEditProject ? '编辑项目' : '新增项目'" description="展示项目名称、地址与简短说明。">
      <form class="grid gap-5" novalidate @submit.prevent="handleSaveProject">
        <label class="grid gap-1.5 text-sm font-medium">
          项目名
          <Input v-model="projectForm.name" placeholder="如：数学游戏" maxlength="100" />
          <span v-if="projectNameError" class="text-xs font-normal text-destructive">{{ projectNameError }}</span>
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          线上地址
          <Input v-model="projectForm.siteUrl" placeholder="https://example.com" maxlength="500" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          源码地址
          <Input v-model="projectForm.sourceUrl" placeholder="https://github.com/xxx/xxx" maxlength="500" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          简介
          <Textarea v-model="projectForm.description" class="min-h-20" maxlength="500" placeholder="1-2 句项目简介" />
        </label>
        <div class="flex justify-end gap-2 pt-1">
          <Button variant="outline" :disabled="projectSaving" @click="showProjectModal = false">取消</Button>
          <Button type="submit" :disabled="projectSaving">{{ projectSaving ? '保存中...' : '保存' }}</Button>
        </div>
      </form>
    </Dialog>

    <Dialog :open="Boolean(deleteTarget)" title="删除项目" :description="deleteTarget ? `确认删除「${deleteTarget.name}」？` : ''" @update:open="(value) => { if (!value && !deleting) deleteTarget = null }">
      <template #footer>
        <Button variant="outline" :disabled="deleting" @click="deleteTarget = null">取消</Button>
        <Button variant="destructive" :disabled="deleting" @click="handleDeleteProject">{{ deleting ? '删除中...' : '删除' }}</Button>
      </template>
    </Dialog>
  </div>
</template>

<style scoped>
.about-preview-body :deep(p) {
  margin: 0 0 12px;
}

.about-preview-body :deep(h3) {
  margin: 12px 0 8px;
}

.about-preview-body :deep(ul),
.about-preview-body :deep(ol) {
  margin: 0 0 12px;
  padding-left: 24px;
}
</style>
