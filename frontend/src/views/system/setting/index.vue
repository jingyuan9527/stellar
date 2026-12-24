<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Input from '@/components/ui/input/Input.vue'
import PageHeading from '@/components/ui/page-heading/PageHeading.vue'
import Select from '@/components/ui/select/Select.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { iconMap } from '@/utils/icons'
import { getSetting, setSetting, getAiModelsByType, testDingTalkNotify } from '@/api/ai'
import type { AiModel } from '@/types/api'
import {
  getSecretBookmarkConfig, resetSecretBookmarkToken, setSecretBookmarkMode, setSecretBookmarkPassword,
} from '@/api/bookmarks'
import { getWeeklyDefaultPrompt, getWeeklySchedule } from '@/api/weekly'
import type { WeeklyScheduleVO } from '@/api/weekly'
import { useSettingStore } from '@/store/setting'
import type { SecretAccessMode, SecretBookmarkConfig } from '@/types/api'

const settingStore = useSettingStore()

// 限流阈值来源 sys_setting，与后端 RateLimitService 内置默认一致；页面未改时后端按内置默认兜底
const form = reactive({
  defaultDaily: 50,
  defaultUserDaily: 200,
})
const saving = ref(false)
const formErrors = reactive({ defaultDaily: '', defaultUserDaily: '' })

async function load() {
  try {
    const [d, u] = await Promise.all([
      getSetting('rate_limit.default_daily'),
      getSetting('rate_limit.default_user_daily'),
    ])
    if (d !== null && d !== undefined && d !== '') form.defaultDaily = Number(d)
    if (u !== null && u !== undefined && u !== '') form.defaultUserDaily = Number(u)
  } catch {
    // 读取失败沿用默认值，错误已由拦截器提示
  }
}

async function handleSave() {
  formErrors.defaultDaily = Number(form.defaultDaily) >= 1 ? '' : '请输入正整数'
  formErrors.defaultUserDaily = Number(form.defaultUserDaily) >= 1 ? '' : '请输入正整数'
  if (formErrors.defaultDaily || formErrors.defaultUserDaily) return
  saving.value = true
  try {
    await setSetting('rate_limit.default_daily', String(form.defaultDaily))
    await setSetting('rate_limit.default_user_daily', String(form.defaultUserDaily))
    window.$message?.success('已保存，限流阈值即时生效')
  } catch {
    // 错误已由拦截器提示
  } finally {
    saving.value = false
  }
}

// ===== 密藏书签配置 =====
const secretConfig = ref<SecretBookmarkConfig | null>(null)
const secretLoading = ref(false)
const secretResetting = ref(false)
const secretPassword = ref('')
const secretPasswordSaving = ref(false)
const secretToggling = ref(false)
const secretModeSaving = ref(false)

/** 三种访问模式：token 即链接钥匙（默认）；password 为固定入口 + 密码；token_password 双重校验 */
const SECRET_MODE_OPTIONS: { label: string; value: SecretAccessMode }[] = [
  { label: '仅 token 链接（默认）', value: 'token' },
  { label: '仅访问密码（固定入口）', value: 'password' },
  { label: 'token + 密码', value: 'token_password' },
]
const secretModeValue = computed({
  get: () => secretConfig.value?.mode,
  set: (value: string | undefined) => {
    if (value === 'token' || value === 'password' || value === 'token_password') {
      void handleModeChange(value)
    }
  },
})
const secretModeLabel: Record<SecretAccessMode, string> = {
  token: '仅 token 保护',
  password: '仅密码访问（固定入口）',
  token_password: 'token + 密码双保护',
}

/** 切换访问模式：成功后整份 config 以后端返回为准（url 随模式变化）；失败时选择器自动回弹 */
async function handleModeChange(mode: SecretAccessMode) {
  secretModeSaving.value = true
  try {
    secretConfig.value = await setSecretBookmarkMode(mode)
    window.$message?.success('访问模式已切换')
  } catch {
    // 密码类模式未设密码会被后端拒绝，错误已由拦截器提示
  } finally {
    secretModeSaving.value = false
  }
}

/**
 * 切换密藏总开关。开关本身常驻可见——若关闭后连开关一起隐藏，
 * 站主将无法重新开启（死锁）。关闭时清空 config，避免陈旧链接残留在页面上。
 */
async function handleToggleSecret(v: boolean) {
  secretToggling.value = true
  try {
    await settingStore.setSecretEnabled(v)
    if (v) {
      await loadSecret()
    } else {
      secretConfig.value = null
      secretPassword.value = ''
    }
    window.$message?.success(v ? '已开启密藏' : '已关闭密藏，后台入口已隐藏')
  } catch {
    // 写入失败时 store 内状态未变更，开关自动回弹
  } finally {
    secretToggling.value = false
  }
}

async function loadSecret() {
  secretLoading.value = true
  try {
    secretConfig.value = await getSecretBookmarkConfig()
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretLoading.value = false
  }
}

function secretLink() {
  if (!secretConfig.value) return ''
  return `${window.location.origin}${secretConfig.value.url}`
}

async function copySecretLink() {
  try {
    await navigator.clipboard.writeText(secretLink())
    window.$message?.success('链接已复制')
  } catch {
    window.$message?.error('复制失败，请手动复制')
  }
}

async function handleResetToken() {
  secretResetting.value = true
  try {
    const res = await resetSecretBookmarkToken()
    secretConfig.value = { ...secretConfig.value!, token: res.token, url: `/bookmarks/secret/${res.token}` }
    window.$message?.success('已重置 token，旧链接失效')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretResetting.value = false
  }
}

async function handleSavePassword() {
  secretPasswordSaving.value = true
  try {
    await setSecretBookmarkPassword(secretPassword.value)
    secretPassword.value = ''
    secretConfig.value = { ...secretConfig.value!, needPassword: true }
    window.$message?.success('密码已设置')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretPasswordSaving.value = false
  }
}

async function handleClearPassword() {
  secretPasswordSaving.value = true
  try {
    await setSecretBookmarkPassword('')
    secretConfig.value = { ...secretConfig.value!, needPassword: false }
    window.$message?.success('已清除密码')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretPasswordSaving.value = false
  }
}

// ===== 钉钉通知推送 =====
const dingForm = reactive({
  enabled: false,
  webhook: '',
  secret: '',
})
const dingSaving = ref(false)
const dingTesting = ref(false)

async function loadDing() {
  try {
    const [e, w, s] = await Promise.all([
      getSetting('notify.dingtalk.enabled'),
      getSetting('notify.dingtalk.webhook'),
      getSetting('notify.dingtalk.secret'),
    ])
    dingForm.enabled = e === '1' || e === 'true'
    dingForm.webhook = w ?? ''
    dingForm.secret = s ?? ''
  } catch {
    // 读取失败沿用默认值
  }
}

async function testDing() {
  if (!dingForm.webhook.trim()) {
    window.$message?.warning('请先填写 Webhook 地址')
    return
  }
  dingTesting.value = true
  try {
    await testDingTalkNotify({ webhook: dingForm.webhook, secret: dingForm.secret })
    window.$message?.success('连接成功，请在钉钉群内查收测试消息')
  } catch {
    // 错误详情（errcode/errmsg）已由拦截器提示
  } finally {
    dingTesting.value = false
  }
}

async function saveDing() {
  dingSaving.value = true
  try {
    await setSetting('notify.dingtalk.enabled', dingForm.enabled ? '1' : '0')
    await setSetting('notify.dingtalk.webhook', dingForm.webhook)
    await setSetting('notify.dingtalk.secret', dingForm.secret)
    window.$message?.success('钉钉通知配置已保存')
  } catch {
    // 错误已由拦截器提示
  } finally {
    dingSaving.value = false
  }
}

// ===== 周报生成配置（model/prompt 走 sys_setting weekly.report.*；自动启停唯一开关在定时任务中心） =====
const weeklyForm = reactive({
  modelId: null as number | null,
  prompt: '',
})
/** 自动生成任务状态（来自定时任务中心 WEEKLY_REPORT 行，只读展示） */
const weeklySchedule = ref<WeeklyScheduleVO | null>(null)
const weeklySaving = ref(false)
const weeklyResetting = ref(false)
const weeklyModelOptions = ref<{ label: string; value: string }[]>([])
const weeklyModelValue = computed({
  get: () => (weeklyForm.modelId === null ? undefined : String(weeklyForm.modelId)),
  set: (value: string | undefined) => {
    weeklyForm.modelId = value ? Number(value) : null
  },
})
const router = useRouter()

function goScheduler() {
  router.push('/system/scheduler')
}

function formatScheduleTime(t: string) {
  const d = new Date(t)
  return isNaN(d.getTime()) ? t : d.toLocaleString('zh-CN', { hour12: false })
}

async function loadWeekly() {
  try {
    const [s, m, p] = await Promise.all([
      getWeeklySchedule(),
      getSetting('weekly.report.model_id'),
      getSetting('weekly.report.prompt'),
    ])
    weeklySchedule.value = s
    weeklyForm.modelId = m ? Number(m) : null
    if (p ?? '') {
      weeklyForm.prompt = p
    } else {
      // 未自定义：直接展示内置默认模板，方便在默认基础上编辑；清空保存可回退「跟随内置」
      try {
        weeklyForm.prompt = await getWeeklyDefaultPrompt()
      } catch {
        // 拉取失败保持留空，仍按内置模板生成
      }
    }
  } catch {
    // 读取失败沿用默认值，错误已由拦截器提示
  }
}

async function loadWeeklyModels() {
  try {
    const models: AiModel[] = await getAiModelsByType('TEXT')
    weeklyModelOptions.value = models.map((m) => ({
      label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
      value: String(m.id),
    }))
  } catch {
    // 模型列表加载失败不阻断配置卡
  }
}

/** 重置提示词：拉取后端内置默认模板（{{weekKey}}/{{records}} 占位符）回填输入框，保存后生效 */
async function resetWeeklyPrompt() {
  weeklyResetting.value = true
  try {
    weeklyForm.prompt = await getWeeklyDefaultPrompt()
    window.$message?.success('已填入内置默认模板，保存后生效')
  } catch {
    // 错误已由拦截器提示
  } finally {
    weeklyResetting.value = false
  }
}

async function saveWeekly() {
  weeklySaving.value = true
  try {
    await setSetting('weekly.report.model_id', weeklyForm.modelId ? String(weeklyForm.modelId) : '')
    await setSetting('weekly.report.prompt', weeklyForm.prompt)
    window.$message?.success('周报生成配置已保存（自动启停见定时任务中心）')
  } catch {
    // 错误已由拦截器提示
  } finally {
    weeklySaving.value = false
  }
}

onMounted(async () => {
  load()
  loadDing()
  loadWeekly()
  loadWeeklyModels()
  // 开关关闭时不拉取密藏配置：config() 有「首次访问自动生成 token」的副作用，关闭期间不应触发生成
  await settingStore.loadSecretEnabled()
  if (settingStore.secretEnabled) {
    loadSecret()
  }
})
</script>

<template>
  <main class="flex min-w-0 flex-col gap-5">
    <PageHeading title="系统设置" description="配置公开访问、默认每日限流、通知、周报与密藏访问规则。" />
    <div class="grid gap-5 xl:grid-cols-2">
    <Card class="p-5">
      <form class="mt-4 grid gap-3" @submit.prevent="handleSave">
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">游客单日限流</span>
          <Input v-model.number="form.defaultDaily" type="number" min="1" step="1" class="sm:max-w-[180px]" :aria-invalid="Boolean(formErrors.defaultDaily)" />
          <span v-if="formErrors.defaultDaily" class="text-xs text-destructive">{{ formErrors.defaultDaily }}</span>
        </label>
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">登录用户单日限流</span>
          <Input v-model.number="form.defaultUserDaily" type="number" min="1" step="1" class="sm:max-w-[180px]" :aria-invalid="Boolean(formErrors.defaultUserDaily)" />
          <span v-if="formErrors.defaultUserDaily" class="text-xs text-destructive">{{ formErrors.defaultUserDaily }}</span>
        </label>
        <div><Button type="submit" :disabled="saving">{{ saving ? '保存中…' : '保存设置' }}</Button></div>
      </form>
      <p class="mb-0 mt-4 text-xs leading-5 text-muted-foreground">限流阈值实时生效，无需重启。个别接口在代码内设更严配额（如图片 2/日），以较低者为准。</p>
    </Card>

    <Card class="p-5">
      <h2 class="m-0 text-base font-semibold text-foreground">通知推送（钉钉）</h2>
      <p class="mb-0 mt-1 text-sm text-muted-foreground">向钉钉机器人发送同步、订单和 AI 任务通知。</p>
      <form class="mt-4 grid gap-3" @submit.prevent="saveDing">
        <label class="flex items-center gap-2 text-sm text-foreground"><input v-model="dingForm.enabled" type="checkbox" />启用推送</label>
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">Webhook 地址</span>
          <Input v-model="dingForm.webhook" placeholder="https://oapi.dingtalk.com/robot/send?access_token=..." />
        </label>
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">加签密钥</span>
          <Input v-model="dingForm.secret" type="password" autocomplete="off" placeholder="机器人安全设置中的加签 secret" />
        </label>
        <div class="flex flex-wrap gap-2"><Button variant="outline" :disabled="dingTesting" @click="testDing">{{ dingTesting ? '测试中…' : '测试连通' }}</Button><Button type="submit" :disabled="dingSaving">{{ dingSaving ? '保存中…' : '保存' }}</Button></div>
      </form>
      <p class="mb-0 mt-4 text-xs leading-5 text-muted-foreground">启用后，备忘同步完成 / 商城订单交付与核销 / AI 图片视频生成完成时将推送至钉钉机器人。未启用或地址为空时不推送。「测试连通」用当前填写的配置真实发送一条测试消息到钉钉群，未保存也可测试。</p>
    </Card>

    <Card class="p-5 xl:col-span-2">
      <div class="flex flex-wrap items-start justify-between gap-2">
        <div><h2 class="m-0 text-base font-semibold text-foreground">周报生成</h2><p class="mb-0 mt-1 text-sm text-muted-foreground">配置生成模型与提示词模板；自动启停由定时任务控制。</p></div>
        <Button variant="outline" size="sm" @click="goScheduler">
          <component :is="iconMap.timer" class="size-4" aria-hidden="true" />定时任务中心
        </Button>
      </div>
      <div class="mt-4 flex flex-wrap items-center gap-2 rounded-md bg-muted/60 px-3 py-2 text-sm">
        <span class="text-muted-foreground">自动生成</span>
        <Badge :variant="weeklySchedule?.enabled ? 'success' : 'secondary'">{{ weeklySchedule?.enabled ? '已开启' : '未启用' }}</Badge>
        <code v-if="weeklySchedule?.cron" class="font-mono text-xs text-foreground">{{ weeklySchedule.cron }}</code>
        <span v-if="weeklySchedule?.enabled && weeklySchedule?.nextRun" class="text-xs text-muted-foreground">下次 {{ formatScheduleTime(weeklySchedule.nextRun) }}</span>
      </div>
      <form class="mt-4 grid gap-4" @submit.prevent="saveWeekly">
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">生成模型</span>
          <Select v-model="weeklyModelValue" clearable :options="weeklyModelOptions" placeholder="留空使用默认文本模型" />
        </label>
        <label class="grid gap-1.5">
          <span class="text-sm text-foreground">提示词模板</span>
          <Textarea v-model="weeklyForm.prompt" class="min-h-36 font-mono text-xs leading-5" placeholder="清空保存=自动跟随内置模板；{{weekKey}} 与 {{records}} 为占位符" />
        </label>
        <div class="flex flex-wrap gap-2"><Button type="submit" :disabled="weeklySaving">{{ weeklySaving ? '保存中…' : '保存' }}</Button><Button variant="outline" :disabled="weeklyResetting" @click="resetWeeklyPrompt">{{ weeklyResetting ? '加载中…' : '重置为默认模板' }}</Button></div>
      </form>
      <p class="mb-0 mt-4 text-xs leading-5 text-muted-foreground">提示词模板默认展示内置模板，可直接修改后保存；清空保存则回退为自动跟随内置模板，<span v-pre>{{weekKey}}</span> 与 <span v-pre>{{records}}</span> 占位符会在生成时替换为周标识与速记内容。自动生成的启用开关与执行节奏由「定时任务中心」的「周报自动生成」任务唯一控制（上方状态实时读取）；关闭后仅可手动生成，手动不受开关限制。</p>
    </Card>

    <Card class="p-5 xl:col-span-2">
      <div class="flex flex-wrap items-start justify-between gap-3">
        <div><h2 class="m-0 text-base font-semibold text-foreground">密藏书签</h2><p class="mb-0 mt-1 text-sm text-muted-foreground">控制密藏入口、访问模式与访问凭证。</p></div>
        <label class="flex items-center gap-2 text-sm text-foreground">
          <input :checked="settingStore.secretEnabled" type="checkbox" :disabled="secretToggling" @change="handleToggleSecret(($event.target as HTMLInputElement).checked)" />
          {{ settingStore.secretEnabled ? '已启用' : '已关闭，后台入口已隐藏' }}
        </label>
      </div>
      <div v-if="settingStore.secretEnabled" class="mt-4">
        <p v-if="secretLoading" class="m-0 text-sm text-muted-foreground">加载中…</p>
        <div v-else-if="secretConfig" class="grid gap-4">
          <label class="grid gap-1.5 sm:max-w-md"><span class="text-sm text-muted-foreground">访问模式</span><Select v-model="secretModeValue" :options="SECRET_MODE_OPTIONS" /></label>
          <div class="flex flex-wrap items-center gap-2"><span class="text-sm text-muted-foreground">访问链接</span><code class="min-w-0 flex-1 break-all rounded-md bg-muted px-2 py-1 text-xs text-foreground">{{ secretLink() }}</code><Button variant="outline" size="sm" @click="copySecretLink">复制</Button></div>
          <form class="flex flex-wrap items-center gap-2" @submit.prevent="handleSavePassword"><span class="text-sm text-muted-foreground">访问密码</span><Input v-model="secretPassword" type="password" autocomplete="new-password" placeholder="设置访问密码（留空保存=清除）" class="max-w-xs" /><Button type="submit" size="sm" :disabled="secretPasswordSaving">设置</Button><Button v-if="secretConfig.needPassword" variant="outline" size="sm" :disabled="secretPasswordSaving" @click="handleClearPassword">清除密码</Button></form>
          <p class="m-0 text-sm text-muted-foreground">当前状态：<span class="text-foreground">{{ secretModeLabel[secretConfig.mode] }}</span></p>
          <div><Button variant="outline" size="sm" :disabled="secretResetting" @click="handleResetToken">{{ secretResetting ? '重置中…' : '重置 token' }}</Button></div>
          <p class="m-0 text-xs leading-5 text-muted-foreground">三种访问模式：「仅 token」凭链接即看（默认）；「仅访问密码」走固定入口，无 token、凭密码进入；「token + 密码」需持有链接并输入密码。切换到密码类模式前需先设置访问密码。重置 token 后旧链接立即失效，所有模式下的已解锁会话一并作废。</p>
        </div>
      </div>
      <p v-else class="mb-0 mt-4 text-xs leading-6 text-muted-foreground">密藏入口已全部隐藏：书签管理中不再出现「密藏」分组、筛选与批量操作，本卡片也不再展示访问链接。已存在的密藏书签数据保持不变，重新开启后即可恢复管理。注意：此前已发出的访问链接仍可直接打开；若要让其失效，请先重新开启，再执行重置 token。</p>
    </Card>
    </div>
  </main>
</template>
