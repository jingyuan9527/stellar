CREATE TABLE IF NOT EXISTS sys_user (
    id                   BIGSERIAL PRIMARY KEY,
    username             VARCHAR(64)  NOT NULL UNIQUE,
    password             VARCHAR(128) NOT NULL,
    nickname             VARCHAR(64),
    avatar               VARCHAR(255),
    email                VARCHAR(128),
    status               SMALLINT     DEFAULT 1,
    must_change_password SMALLINT     DEFAULT 0,
    deleted              SMALLINT     DEFAULT 0,
    create_time          TIMESTAMP,
    update_time          TIMESTAMP
);

-- 老库补列（幂等）：S3 首次登录强制改密标记，已有账号保持 0 不强制
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS must_change_password SMALLINT DEFAULT 0;

-- 老库补列（幂等）：邮箱（注册填写/自助绑定），用于邮箱验证码找回密码
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS email VARCHAR(128);

-- sys_user 扩展：角色。管理员单一来源，@AdminOnly 切面按此判定（替代旧 shop.admin.users 名单）
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS role VARCHAR(20);
COMMENT ON COLUMN sys_user.role IS '角色: admin管理员 / user普通用户';

-- 存量回填（仅 NULL 行，一次性）：旧 shop.admin.users 名单中的账号升为 admin，其余补 user。
-- 只在首次加列时执行，此后角色以本列为准，改名单不再影响角色（避免每次启动覆盖手工调整）。
UPDATE sys_user SET role = 'admin'
WHERE role IS NULL
  AND username IN (
    SELECT trim(t) FROM unnest(string_to_array(
        COALESCE((SELECT setting_value FROM sys_setting WHERE setting_key = 'shop.admin.users'), 'admin'),
        ',')) AS t
    WHERE trim(t) <> '');
UPDATE sys_user SET role = 'user' WHERE role IS NULL;

COMMENT ON TABLE  sys_user IS '系统用户表';
COMMENT ON COLUMN sys_user.id IS '主键';
COMMENT ON COLUMN sys_user.username IS '用户名';
COMMENT ON COLUMN sys_user.password IS '密码(BCrypt)';
COMMENT ON COLUMN sys_user.nickname IS '昵称';
COMMENT ON COLUMN sys_user.avatar IS '头像URL';
COMMENT ON COLUMN sys_user.email IS '邮箱(注册填写/自助绑定，用于验证码找回密码)';
COMMENT ON COLUMN sys_user.status IS '状态: 0禁用 1启用';
COMMENT ON COLUMN sys_user.must_change_password IS '是否强制改密: 0否 1是（默认口令首次登录后强制改密）';
COMMENT ON COLUMN sys_user.deleted IS '逻辑删除: 0未删 1已删';
COMMENT ON COLUMN sys_user.create_time IS '创建时间';
COMMENT ON COLUMN sys_user.update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS sys_log (
    id              BIGSERIAL PRIMARY KEY,
    module          VARCHAR(64),
    operation_type  VARCHAR(32),
    operator        VARCHAR(64),
    request_method  VARCHAR(10),
    request_url     VARCHAR(255),
    java_method     VARCHAR(255),
    params          TEXT,
    status          SMALLINT,
    error_msg       TEXT,
    ip              VARCHAR(64),
    duration        BIGINT,
    create_time     TIMESTAMP
);

COMMENT ON TABLE  sys_log IS '系统操作日志表';
COMMENT ON COLUMN sys_log.id IS '主键';
COMMENT ON COLUMN sys_log.module IS '操作模块';
COMMENT ON COLUMN sys_log.operation_type IS '操作类型: LOGIN/LOGOUT/INSERT/UPDATE/DELETE/QUERY/EXPORT/OTHER';
COMMENT ON COLUMN sys_log.operator IS '操作人用户名';
COMMENT ON COLUMN sys_log.request_method IS 'HTTP请求方法';
COMMENT ON COLUMN sys_log.request_url IS '请求URL';
COMMENT ON COLUMN sys_log.java_method IS '执行Java方法(类.方法)';
COMMENT ON COLUMN sys_log.params IS '请求参数(已脱敏)';
COMMENT ON COLUMN sys_log.status IS '操作状态: 1成功 0失败';
COMMENT ON COLUMN sys_log.error_msg IS '异常信息';
COMMENT ON COLUMN sys_log.ip IS '操作IP';
COMMENT ON COLUMN sys_log.duration IS '执行耗时(ms)';
COMMENT ON COLUMN sys_log.create_time IS '创建时间';

CREATE INDEX IF NOT EXISTS idx_sys_log_create_time ON sys_log (create_time DESC);
CREATE INDEX IF NOT EXISTS idx_sys_log_operator ON sys_log (operator);
CREATE INDEX IF NOT EXISTS idx_sys_log_module ON sys_log (module);
CREATE INDEX IF NOT EXISTS idx_sys_log_status ON sys_log (status);
CREATE INDEX IF NOT EXISTS idx_sys_log_op_time ON sys_log (operator, create_time DESC);



-- AI 配置表（项目级单一配置）
CREATE TABLE IF NOT EXISTS sys_ai_config (
    id          BIGSERIAL PRIMARY KEY,
    endpoint    VARCHAR(500) DEFAULT '',
    api_key     VARCHAR(500) DEFAULT '',
    model       VARCHAR(200) DEFAULT '',
    create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_ai_config IS 'AI 配置表';
COMMENT ON COLUMN sys_ai_config.id IS '主键';
COMMENT ON COLUMN sys_ai_config.endpoint IS 'LLM 接口基础地址';
COMMENT ON COLUMN sys_ai_config.api_key IS 'API Key';
COMMENT ON COLUMN sys_ai_config.model IS '默认模型名称';
COMMENT ON COLUMN sys_ai_config.create_time IS '创建时间';
COMMENT ON COLUMN sys_ai_config.update_time IS '更新时间';

-- 神奇海螺 AI 匹配开关（关闭后纯随机，不调 LLM）
ALTER TABLE sys_ai_config ADD COLUMN IF NOT EXISTS conch_ai_enabled SMALLINT DEFAULT 1;
COMMENT ON COLUMN sys_ai_config.conch_ai_enabled IS '神奇海螺AI匹配开关: 0关闭(纯随机) 1开启(AI语义匹配)';

-- 最近一次拉取到的可用模型列表（逗号分隔），前端切换选择用，重新拉取时覆盖
ALTER TABLE sys_ai_config ADD COLUMN IF NOT EXISTS available_models TEXT;
COMMENT ON COLUMN sys_ai_config.available_models IS '最近拉取到的可用模型列表(逗号分隔),重新拉取时覆盖';

-- AI 提示词模板表
CREATE TABLE IF NOT EXISTS sys_ai_template (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    platform    VARCHAR(50) NOT NULL DEFAULT 'custom',
    prompt      TEXT NOT NULL,
    built_in    SMALLINT DEFAULT 0,
    creator_id  BIGINT,
    create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted     SMALLINT DEFAULT 0
);
COMMENT ON TABLE  sys_ai_template IS 'AI 提示词模板表';
COMMENT ON COLUMN sys_ai_template.id IS '主键';
COMMENT ON COLUMN sys_ai_template.name IS '模板名称';
COMMENT ON COLUMN sys_ai_template.platform IS '适用平台: bilibili/douyin/xiaohongshu/custom';
COMMENT ON COLUMN sys_ai_template.prompt IS '提示词内容,含 {{topic}} 占位符';
COMMENT ON COLUMN sys_ai_template.built_in IS '是否内置: 0否 1是';
COMMENT ON COLUMN sys_ai_template.creator_id IS '创建人ID';
COMMENT ON COLUMN sys_ai_template.create_time IS '创建时间';
COMMENT ON COLUMN sys_ai_template.update_time IS '更新时间';
COMMENT ON COLUMN sys_ai_template.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_sys_ai_template_platform ON sys_ai_template (platform);

-- 菜单可见性配置表（控制哪些路由对游客公开）
CREATE TABLE IF NOT EXISTS sys_menu_visibility (
    id              BIGSERIAL PRIMARY KEY,
    route_key       VARCHAR(100) NOT NULL UNIQUE,
    route_name      VARCHAR(100),
    parent_key      VARCHAR(100),
    public_visible  SMALLINT DEFAULT 0,
    sort_order      INT DEFAULT 0,
    create_time     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_menu_visibility IS '菜单可见性配置表';
COMMENT ON COLUMN sys_menu_visibility.id IS '主键';
COMMENT ON COLUMN sys_menu_visibility.route_key IS '前端路由 key（与 useMenu 生成 key 一致，如 /tts/edge）';
COMMENT ON COLUMN sys_menu_visibility.route_name IS '路由名称（展示用）';
COMMENT ON COLUMN sys_menu_visibility.parent_key IS '父菜单 key（便于分组展示，如 /tts）';
COMMENT ON COLUMN sys_menu_visibility.public_visible IS '是否对游客公开: 0否 1是';
COMMENT ON COLUMN sys_menu_visibility.sort_order IS '排序';
COMMENT ON COLUMN sys_menu_visibility.create_time IS '创建时间';
COMMENT ON COLUMN sys_menu_visibility.update_time IS '更新时间';

-- 个人介绍表（单条配置，落地页用）
CREATE TABLE IF NOT EXISTS sys_profile (
    id           BIGSERIAL PRIMARY KEY,
    nickname     VARCHAR(64),
    avatar       VARCHAR(500),
    bio          TEXT,
    skills       VARCHAR(500),
    links        TEXT,
    update_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_profile IS '个人介绍表(单条)';
COMMENT ON COLUMN sys_profile.id IS '主键(固定1)';
COMMENT ON COLUMN sys_profile.nickname IS '昵称';
COMMENT ON COLUMN sys_profile.avatar IS '头像URL';
COMMENT ON COLUMN sys_profile.bio IS '简介';
COMMENT ON COLUMN sys_profile.skills IS '技能标签,逗号分隔';
COMMENT ON COLUMN sys_profile.links IS '外链JSON,如 {github,email,site}';
COMMENT ON COLUMN sys_profile.update_time IS '更新时间';

-- sys_profile 扩展字段（简历式 about 页用）。idempotent，已存在则跳过。
ALTER TABLE sys_profile ADD COLUMN IF NOT EXISTS title    VARCHAR(100);
ALTER TABLE sys_profile ADD COLUMN IF NOT EXISTS about    TEXT;
ALTER TABLE sys_profile ADD COLUMN IF NOT EXISTS location VARCHAR(100);
COMMENT ON COLUMN sys_profile.title IS '头衔(如 全栈开发 / 运维)';
COMMENT ON COLUMN sys_profile.about IS '关于我富文本(HTML,前端 v-html 渲染)';
COMMENT ON COLUMN sys_profile.location IS '所在地';

-- 个人项目展示表（about 页公开展示，多条）
CREATE TABLE IF NOT EXISTS sys_profile_project (
    id           BIGSERIAL PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    site_url     VARCHAR(500),
    source_url   VARCHAR(500),
    description  VARCHAR(500),
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_profile_project IS '个人项目展示(about 页公开)';
COMMENT ON COLUMN sys_profile_project.id IS '主键';
COMMENT ON COLUMN sys_profile_project.name IS '项目名';
COMMENT ON COLUMN sys_profile_project.site_url IS '线上地址(可空,为空则不展示访问按钮)';
COMMENT ON COLUMN sys_profile_project.source_url IS '源码地址(如 GitHub,可空)';
COMMENT ON COLUMN sys_profile_project.description IS '简介(1-2 句)';
COMMENT ON COLUMN sys_profile_project.create_time IS '创建时间';
COMMENT ON COLUMN sys_profile_project.update_time IS '更新时间';

-- AI token 消费记录表（计费/统计用）
CREATE TABLE IF NOT EXISTS sys_ai_usage (
    id                BIGSERIAL PRIMARY KEY,
    subject_type      VARCHAR(16) NOT NULL,
    subject_id        VARCHAR(64) NOT NULL,
    model             VARCHAR(100),
    prompt_tokens     INT DEFAULT 0,
    completion_tokens INT DEFAULT 0,
    total_tokens      INT DEFAULT 0,
    source            VARCHAR(16) DEFAULT 'usage',
    create_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_ai_usage IS 'AI token 消费记录表';
COMMENT ON COLUMN sys_ai_usage.id IS '主键';
COMMENT ON COLUMN sys_ai_usage.subject_type IS '主体类型: account/ip';
COMMENT ON COLUMN sys_ai_usage.subject_id IS '主体ID: userId 或 IP';
COMMENT ON COLUMN sys_ai_usage.model IS 'LLM 模型名';
COMMENT ON COLUMN sys_ai_usage.prompt_tokens IS '输入 token 数';
COMMENT ON COLUMN sys_ai_usage.completion_tokens IS '输出 token 数';
COMMENT ON COLUMN sys_ai_usage.total_tokens IS '总 token 数';
COMMENT ON COLUMN sys_ai_usage.source IS 'token 来源: usage(LLM返回) / estimate(字符估算)';
COMMENT ON COLUMN sys_ai_usage.create_time IS '调用时间';
CREATE INDEX IF NOT EXISTS idx_sys_ai_usage_subject ON sys_ai_usage (subject_type, subject_id, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_sys_ai_usage_create_time ON sys_ai_usage (create_time DESC);

-- 游戏成绩排行榜表（数学游戏等，游客可提交、登录可跨设备）
CREATE TABLE IF NOT EXISTS sys_game_score (
    id           BIGSERIAL PRIMARY KEY,
    player_name  VARCHAR(64) NOT NULL,
    score        INT NOT NULL,
    total_time   INT NOT NULL,
    accuracy     DOUBLE PRECISION NOT NULL,
    user_id      BIGINT,
    ip           VARCHAR(64),
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_game_score IS '游戏成绩排行榜表';
COMMENT ON COLUMN sys_game_score.id IS '主键';
COMMENT ON COLUMN sys_game_score.player_name IS '玩家名称(游客填/登录取昵称)';
COMMENT ON COLUMN sys_game_score.score IS '得分(答对题数)';
COMMENT ON COLUMN sys_game_score.total_time IS '用时(秒)';
COMMENT ON COLUMN sys_game_score.accuracy IS '正确率(%)';
COMMENT ON COLUMN sys_game_score.user_id IS '登录用户ID(可空,游客为NULL)';
COMMENT ON COLUMN sys_game_score.ip IS '提交IP(反作弊/统计)';
COMMENT ON COLUMN sys_game_score.create_time IS '提交时间';
CREATE INDEX IF NOT EXISTS idx_sys_game_score_rank ON sys_game_score (score DESC, total_time ASC);

-- 文件表（图片等，二进制存数据库，无磁盘依赖）
CREATE TABLE IF NOT EXISTS sys_file (
    id            BIGSERIAL PRIMARY KEY,
    original_name VARCHAR(255),
    ext           VARCHAR(32),
    content_type  VARCHAR(100),
    size          BIGINT,
    data          BYTEA,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_file IS '文件表(图片等,二进制存数据库)';
COMMENT ON COLUMN sys_file.id IS '主键';
COMMENT ON COLUMN sys_file.original_name IS '原始文件名';
COMMENT ON COLUMN sys_file.ext IS '扩展名(小写)';
COMMENT ON COLUMN sys_file.content_type IS 'MIME类型';
COMMENT ON COLUMN sys_file.size IS '文件大小(字节)';
COMMENT ON COLUMN sys_file.data IS '文件二进制数据';
COMMENT ON COLUMN sys_file.create_time IS '上传时间';

-- sys_file 扩展：记录上传者（历史数据/系统生成为 NULL）
ALTER TABLE sys_file ADD COLUMN IF NOT EXISTS user_id BIGINT;
COMMENT ON COLUMN sys_file.user_id IS '上传者用户ID(可空,历史数据/系统生成为NULL)';
CREATE INDEX IF NOT EXISTS idx_sys_file_user_id ON sys_file (user_id);
CREATE INDEX IF NOT EXISTS idx_sys_file_create_time ON sys_file (create_time DESC);

-- sys_file 扩展：游客可见性（默认私有，防匿名枚举 id 拖库；公开场景需显式标记）
ALTER TABLE sys_file ADD COLUMN IF NOT EXISTS is_public SMALLINT DEFAULT 0;
COMMENT ON COLUMN sys_file.is_public IS '游客可见: 0私有(仅上传者可读) 1公开';

-- sys_file 扩展：来源用途标注（上传时由调用方传入，便于文件管理与删除引用提示）
ALTER TABLE sys_file ADD COLUMN IF NOT EXISTS source VARCHAR(32) DEFAULT '';
COMMENT ON COLUMN sys_file.source IS '来源: profile-avatar头像 conch-audio海螺音频 shop-content商品兑换内容 ai-chat/ai-image/ai-video等AI产物';

-- 神奇海螺预设回答表（管理员上传音频+文本，AI 按问题语义匹配）
CREATE TABLE IF NOT EXISTS conch_answer (
    id                BIGSERIAL PRIMARY KEY,
    answer_text       VARCHAR(200) NOT NULL,
    match_description VARCHAR(500),
    file_id           BIGINT NOT NULL,
    enabled           SMALLINT DEFAULT 1,
    sort_order        INT DEFAULT 0,
    hits              BIGINT DEFAULT 0,
    create_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted           SMALLINT DEFAULT 0
);
COMMENT ON TABLE  conch_answer IS '神奇海螺预设回答表';
COMMENT ON COLUMN conch_answer.id IS '主键';
COMMENT ON COLUMN conch_answer.answer_text IS '回答文本(如 确实如此)';
COMMENT ON COLUMN conch_answer.match_description IS '匹配描述(辅助 LLM 语义匹配)';
COMMENT ON COLUMN conch_answer.file_id IS '音频文件ID(引用 sys_file.id)';
COMMENT ON COLUMN conch_answer.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN conch_answer.sort_order IS '排序';
COMMENT ON COLUMN conch_answer.create_time IS '创建时间';
COMMENT ON COLUMN conch_answer.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_conch_answer_enabled ON conch_answer (enabled, sort_order);

-- 存量回填：落地页头像与海螺预设音频历史上对游客开放，保持兼容
-- （幂等回填，本地 sql.init=always 每次启动重跑会覆盖手工改私有的记录，属预期取舍）
UPDATE sys_file f SET is_public = 1
WHERE f.is_public = 0
  AND (
      EXISTS (SELECT 1 FROM sys_profile p WHERE p.avatar LIKE '/file/%'
              AND substring(p.avatar FROM '^/file/([0-9]+)$') = f.id::text)
      OR EXISTS (SELECT 1 FROM sys_user u WHERE u.avatar LIKE '/file/%'
              AND substring(u.avatar FROM '^/file/([0-9]+)$') = f.id::text)
      OR EXISTS (SELECT 1 FROM conch_answer c WHERE c.deleted = 0 AND c.file_id = f.id)
  );

-- 神奇海螺提问历史表（记录用户问题与命中的预设，不记 IP）
CREATE TABLE IF NOT EXISTS conch_record (
    id           BIGSERIAL PRIMARY KEY,
    question_text VARCHAR(500) NOT NULL,
    answer_id    BIGINT,
    user_id      BIGINT,
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted      SMALLINT DEFAULT 0
);
COMMENT ON TABLE  conch_record IS '神奇海螺提问历史表';
COMMENT ON COLUMN conch_record.id IS '主键';
COMMENT ON COLUMN conch_record.question_text IS '用户提问文本';
COMMENT ON COLUMN conch_record.answer_id IS '命中的预设回答ID';
COMMENT ON COLUMN conch_record.user_id IS '登录用户ID(可空,游客为NULL)';
COMMENT ON COLUMN conch_record.create_time IS '提问时间';
COMMENT ON COLUMN conch_record.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_conch_record_create_time ON conch_record (create_time DESC);

-- AI 供应商表（多供应商，每组 endpoint+apiKey 对应多个模型）
CREATE TABLE IF NOT EXISTS sys_ai_provider (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(100) NOT NULL,
    endpoint         VARCHAR(500) NOT NULL DEFAULT '',
    api_key          VARCHAR(500) NOT NULL DEFAULT '',
    available_models TEXT,
    enabled          SMALLINT NOT NULL DEFAULT 1,
    sort_order       INT NOT NULL DEFAULT 0,
    create_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_ai_provider IS 'AI 供应商表(多供应商,每组 endpoint+apiKey)';
COMMENT ON COLUMN sys_ai_provider.id IS '主键';
COMMENT ON COLUMN sys_ai_provider.name IS '供应商显示名(如 OpenAI/通义)';
COMMENT ON COLUMN sys_ai_provider.endpoint IS 'LLM 接口基础地址';
COMMENT ON COLUMN sys_ai_provider.api_key IS 'API Key(返回前端时脱敏)';
COMMENT ON COLUMN sys_ai_provider.available_models IS '最近拉取到的可用模型列表(逗号分隔),重新拉取时覆盖';
COMMENT ON COLUMN sys_ai_provider.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN sys_ai_provider.sort_order IS '排序';
COMMENT ON COLUMN sys_ai_provider.create_time IS '创建时间';
COMMENT ON COLUMN sys_ai_provider.update_time IS '更新时间';

-- AI 模型表（供应商下多个模型，带类型标签，按类型设默认）
CREATE TABLE IF NOT EXISTS sys_ai_model (
    id           BIGSERIAL PRIMARY KEY,
    provider_id  BIGINT NOT NULL,
    model        VARCHAR(200) NOT NULL,
    model_type   VARCHAR(32) NOT NULL DEFAULT 'TEXT',
    enabled      SMALLINT NOT NULL DEFAULT 1,
    is_default   SMALLINT NOT NULL DEFAULT 0,
    sort_order   INT NOT NULL DEFAULT 0,
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_ai_model IS 'AI 模型表(供应商下多模型,带类型标签)';
COMMENT ON COLUMN sys_ai_model.id IS '主键';
COMMENT ON COLUMN sys_ai_model.provider_id IS '供应商ID(引用 sys_ai_provider.id)';
COMMENT ON COLUMN sys_ai_model.model IS '模型名称';
COMMENT ON COLUMN sys_ai_model.model_type IS '模型类型: TEXT/IMAGE/AUDIO/EMBEDDING/VIDEO(字典 model_type)';
COMMENT ON COLUMN sys_ai_model.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN sys_ai_model.is_default IS '该类型下默认: 0否 1是(同类型互斥)';
COMMENT ON COLUMN sys_ai_model.sort_order IS '排序';
COMMENT ON COLUMN sys_ai_model.create_time IS '创建时间';
COMMENT ON COLUMN sys_ai_model.update_time IS '更新时间';
CREATE INDEX IF NOT EXISTS idx_sys_ai_model_provider ON sys_ai_model (provider_id);
CREATE INDEX IF NOT EXISTS idx_sys_ai_model_type_default ON sys_ai_model (model_type, is_default);

-- 字典类型表（管理枚举值集合，如 model_type 的可选值）
CREATE TABLE IF NOT EXISTS sys_dict_type (
    id           BIGSERIAL PRIMARY KEY,
    dict_code    VARCHAR(64) NOT NULL UNIQUE,
    dict_name    VARCHAR(100) NOT NULL,
    enabled      SMALLINT NOT NULL DEFAULT 1,
    sort_order   INT NOT NULL DEFAULT 0,
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_dict_type IS '字典类型表(管理枚举值集合)';
COMMENT ON COLUMN sys_dict_type.id IS '主键';
COMMENT ON COLUMN sys_dict_type.dict_code IS '字典编码(唯一,如 model_type)';
COMMENT ON COLUMN sys_dict_type.dict_name IS '字典中文名';
COMMENT ON COLUMN sys_dict_type.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN sys_dict_type.sort_order IS '排序';
COMMENT ON COLUMN sys_dict_type.create_time IS '创建时间';
COMMENT ON COLUMN sys_dict_type.update_time IS '更新时间';

-- 字典数据表（某字典类型下的具体可选值）
CREATE TABLE IF NOT EXISTS sys_dict_data (
    id           BIGSERIAL PRIMARY KEY,
    dict_code    VARCHAR(64) NOT NULL,
    value        VARCHAR(64) NOT NULL,
    label        VARCHAR(100) NOT NULL,
    sort_order   INT NOT NULL DEFAULT 0,
    enabled      SMALLINT NOT NULL DEFAULT 1,
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_dict_data IS '字典数据表(某字典类型下的可选值)';
COMMENT ON COLUMN sys_dict_data.id IS '主键';
COMMENT ON COLUMN sys_dict_data.dict_code IS '所属字典编码(引用 sys_dict_type.dict_code)';
COMMENT ON COLUMN sys_dict_data.value IS '字典值(如 TEXT/IMAGE)';
COMMENT ON COLUMN sys_dict_data.label IS '显示标签(如 文本对话/图片生成)';
COMMENT ON COLUMN sys_dict_data.sort_order IS '排序';
COMMENT ON COLUMN sys_dict_data.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN sys_dict_data.create_time IS '创建时间';
COMMENT ON COLUMN sys_dict_data.update_time IS '更新时间';
CREATE INDEX IF NOT EXISTS idx_sys_dict_data_code ON sys_dict_data (dict_code, enabled, sort_order);

-- 系统设置表（全局开关/单值配置，如 conch_ai_enabled）
CREATE TABLE IF NOT EXISTS sys_setting (
    id            BIGSERIAL PRIMARY KEY,
    setting_key   VARCHAR(100) NOT NULL UNIQUE,
    setting_value VARCHAR(500),
    description   VARCHAR(255),
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  sys_setting IS '系统设置表(全局开关/单值配置)';
COMMENT ON COLUMN sys_setting.id IS '主键';
COMMENT ON COLUMN sys_setting.setting_key IS '设置键(唯一,如 conch_ai_enabled)';
COMMENT ON COLUMN sys_setting.setting_value IS '设置值';
COMMENT ON COLUMN sys_setting.description IS '说明';
COMMENT ON COLUMN sys_setting.create_time IS '创建时间';
COMMENT ON COLUMN sys_setting.update_time IS '更新时间';

-- 字典种子：model_type（AI 模型类型，预留多种）
INSERT INTO sys_dict_type (dict_code, dict_name, enabled, sort_order)
SELECT 'model_type', 'AI模型类型', 1, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_code = 'model_type');

INSERT INTO sys_dict_data (dict_code, value, label, sort_order, enabled)
SELECT 'model_type', 'TEXT', '文本对话', 1, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_code = 'model_type' AND value = 'TEXT');
INSERT INTO sys_dict_data (dict_code, value, label, sort_order, enabled)
SELECT 'model_type', 'IMAGE', '图片生成', 2, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_code = 'model_type' AND value = 'IMAGE');
INSERT INTO sys_dict_data (dict_code, value, label, sort_order, enabled)
SELECT 'model_type', 'AUDIO', '语音合成', 3, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_code = 'model_type' AND value = 'AUDIO');
INSERT INTO sys_dict_data (dict_code, value, label, sort_order, enabled)
SELECT 'model_type', 'EMBEDDING', '向量嵌入', 4, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_code = 'model_type' AND value = 'EMBEDDING');
INSERT INTO sys_dict_data (dict_code, value, label, sort_order, enabled)
SELECT 'model_type', 'VIDEO', '视频生成', 5, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_code = 'model_type' AND value = 'VIDEO');

-- 迁移：sys_ai_config id=1 的单条配置 → 一条 sys_ai_provider + 一条 TEXT 默认模型；
-- conch_ai_enabled → sys_setting。幂等（目标表已有数据则跳过）。
-- 用纯 SQL 而非 DO 块，避免 Spring ScriptUtils 按分号截断 PL/pgSQL 的 dollar quote。

-- 供应商迁移：仅当 provider 表为空时，从旧配置取 endpoint/apiKey/available_models
INSERT INTO sys_ai_provider (name, endpoint, api_key, available_models, enabled, sort_order, create_time, update_time)
SELECT '默认供应商', endpoint, api_key, available_models, 1, 0, NOW(), NOW()
FROM sys_ai_config
WHERE id = 1
  AND endpoint IS NOT NULL
  AND endpoint <> ''
  AND NOT EXISTS (SELECT 1 FROM sys_ai_provider);

-- 模型迁移：仅当 model 表为空且 provider 表非空时，从旧配置取 model 名挂到首个供应商
INSERT INTO sys_ai_model (provider_id, model, model_type, enabled, is_default, sort_order, create_time, update_time)
SELECT (SELECT id FROM sys_ai_provider ORDER BY id LIMIT 1),
       model, 'TEXT', 1, 1, 0, NOW(), NOW()
FROM sys_ai_config
WHERE id = 1
  AND model IS NOT NULL
  AND model <> ''
  AND NOT EXISTS (SELECT 1 FROM sys_ai_model)
  AND EXISTS (SELECT 1 FROM sys_ai_provider);

-- conch_ai_enabled → sys_setting（幂等，无旧配置则默认 1）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'conch_ai_enabled',
       COALESCE((SELECT conch_ai_enabled::text FROM sys_ai_config WHERE id = 1 LIMIT 1), '1'),
       '神奇海螺AI匹配开关: 0关闭(纯随机) 1开启(AI语义匹配)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'conch_ai_enabled');

-- chat_tts_engine → sys_setting（聊天 TTS 引擎开关，用户未选音色时兜底；ai=优先AI失败降级Edge，edge=直接Edge）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'chat_tts_engine', 'ai',
       '聊天TTS引擎: ai(优先AI失败降级Edge) / edge(直接Edge); 用户在聊天页选了具体音色则覆盖此开关', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'chat_tts_engine');

-- 备忘同步（Memos）配置 → sys_setting（上线后由用户在「备忘同步」页配置）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'memos_base_url', '',
       'Memos 实例域名(如 https://memo.booksy.cf, 末尾不带/)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'memos_base_url');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'memos_token', '',
       'Memos API Token(个人 Access Token)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'memos_token');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'memo_tag_prompt',
       '你是笔记标签生成助手。为下面的笔记内容生成 2-5 个简洁准确的中文标签。\n要求：\n- 只输出标签本身，用顿号或逗号分隔，放在一行\n- 不要输出编号、解释或多余文字\n- 标签要精准概括笔记主题\n\n笔记内容：\n{{content}}',
       'AI 打标签提示词模板(含 {{content}} 占位符)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'memo_tag_prompt');

-- 商城邮件/管理配置 → sys_setting（页面可配，热加载）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.enabled', 'false', '商城邮件交付开关(true=SMTP真发 false=仅日志)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.enabled');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.admin.users', 'admin', '商城管理员用户名(逗号分隔)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.admin.users');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.host', 'smtp.qq.com', 'SMTP服务器地址', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.host');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.port', '465', 'SMTP端口(常用: 465/SSL, 587/STARTTLS)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.port');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.username', '', 'SMTP发件人账号(如 xxx@qq.com)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.username');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.password', '', 'SMTP授权码(非登录密码，QQ邮箱在 设置→账户→POP3 开启后获取)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.password');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'shop.mail.ssl', 'true', 'SMTP SSL开关(true=465端口 false=587端口)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'shop.mail.ssl');

-- 注册/用户管理配置 → sys_setting（页面可改，热加载）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'system.register.enabled', 'true', '开放注册开关(true=允许自助注册 false=关闭注册入口)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'system.register.enabled');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'system.user.init-password', 'Stellar@123456', '用户初始密码(admin建号/重置密码的默认口令，登录后强制修改)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'system.user.init-password');

-- 单日限流阈值 → sys_setting（后台「系统设置」页可改，热加载；RateLimitService 未配时回退内置默认）
INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'rate_limit.default_daily', '50', '游客单日限流阈值(@RateLimit 未显式指定 daily 时生效)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'rate_limit.default_daily');

INSERT INTO sys_setting (setting_key, setting_value, description, create_time, update_time)
SELECT 'rate_limit.default_user_daily', '200', '登录用户单日限流阈值(@RateLimit 未显式指定 loginDaily 时生效)', NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_setting WHERE setting_key = 'rate_limit.default_user_daily');

-- ===== 备忘同步（Memos 笔记备份 + AI 打标签）=====
-- 全量拉取 memo.booksy.cf 笔记备份到本地；远端删除 → 本地标记删除；AI 标签写回远端(content 追加 #标签)。
CREATE TABLE IF NOT EXISTS memos_note (
    id                 BIGSERIAL PRIMARY KEY,
    uid                VARCHAR(64) NOT NULL UNIQUE,
    content            TEXT NOT NULL,
    tags               VARCHAR(1000),
    tags_synced        SMALLINT DEFAULT 1,
    remote_deleted     SMALLINT DEFAULT 0,
    remote_create_time TIMESTAMP,
    remote_update_time TIMESTAMP,
    create_time        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time        TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  memos_note IS '备忘同步笔记备份表(Memos全量拉取)';
COMMENT ON COLUMN memos_note.id IS '主键';
COMMENT ON COLUMN memos_note.uid IS 'Memos 笔记 UID(远端唯一标识)';
COMMENT ON COLUMN memos_note.content IS '笔记原文(Markdown, 去除尾部 #标签 块)';
COMMENT ON COLUMN memos_note.tags IS '当前有效标签(逗号分隔, 远端解析+AI新增)';
COMMENT ON COLUMN memos_note.tags_synced IS '标签是否已写回远端: 0待写回 1已同步(含无标签)';
COMMENT ON COLUMN memos_note.remote_deleted IS '远端是否已删除: 0存活 1标记删除';
COMMENT ON COLUMN memos_note.remote_create_time IS '远端创建时间';
COMMENT ON COLUMN memos_note.remote_update_time IS '远端更新时间';
COMMENT ON COLUMN memos_note.create_time IS '本地入库时间';
COMMENT ON COLUMN memos_note.update_time IS '本地更新时间';
CREATE INDEX IF NOT EXISTS idx_memos_note_uid ON memos_note (uid);
CREATE INDEX IF NOT EXISTS idx_memos_note_remote_deleted ON memos_note (remote_deleted, tags_synced);
-- 备忘笔记 RAG：笔记向量（JSON 数组文本 [v1,v2,...]），聊天时检索备份笔记注入问答，无 pgvector 依赖
ALTER TABLE memos_note ADD COLUMN IF NOT EXISTS embedding TEXT;
COMMENT ON COLUMN memos_note.embedding IS '笔记向量(JSON数组文本 [v1,v2,...]),备忘RAG内存余弦检索用,空=未向量化';
-- 冲突裁决：本地可编辑正文后，双向变更（远端有更新 且 本地有未写回编辑）→ 置 conflict 待用户选方向
ALTER TABLE memos_note ADD COLUMN IF NOT EXISTS local_edited SMALLINT DEFAULT 0;
COMMENT ON COLUMN memos_note.local_edited IS '正文是否本地已编辑未同步: 0无 1有(待写回或冲突裁决)';
ALTER TABLE memos_note ADD COLUMN IF NOT EXISTS conflict SMALLINT DEFAULT 0;
COMMENT ON COLUMN memos_note.conflict IS '是否与远端冲突待裁决: 0否 1是(自动同步跳过,由用户选以远端/以本地为准)';
CREATE INDEX IF NOT EXISTS idx_memos_note_conflict ON memos_note (conflict);
-- 备忘搜索 content/tags 走 LIKE '%kw%'，btree 无法命中；pg_trgm(trusted 扩展，库主可建) GIN 索引让关键词搜索避免全表扫
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX IF NOT EXISTS idx_memos_note_content_trgm ON memos_note USING gin (content gin_trgm_ops);

-- 备忘同步状态：每次定时/手动「立即同步」落一条，用户可在备忘页查看；3 天前的记录由同步任务顺带清理
CREATE TABLE IF NOT EXISTS memos_sync_log (
    id              BIGSERIAL PRIMARY KEY,
    trigger_type    VARCHAR(16) NOT NULL DEFAULT 'scheduled',
    status          VARCHAR(16) NOT NULL,
    fetched         INT NOT NULL DEFAULT 0,
    created         INT NOT NULL DEFAULT 0,
    updated         INT NOT NULL DEFAULT 0,
    marked_deleted  INT NOT NULL DEFAULT 0,
    errors          INT NOT NULL DEFAULT 0,
    duration_ms     BIGINT,
    error_message   TEXT,
    create_time     TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  memos_sync_log IS '备忘同步状态记录(定时/手动,保留3天)';
COMMENT ON COLUMN memos_sync_log.id IS '主键';
COMMENT ON COLUMN memos_sync_log.trigger_type IS '触发方式: scheduled定时 / manual手动';
COMMENT ON COLUMN memos_sync_log.status IS '状态: success成功 / partial部分失败 / failed失败 / skipped未配置跳过';
COMMENT ON COLUMN memos_sync_log.fetched IS '远端拉取条数';
COMMENT ON COLUMN memos_sync_log.created IS '本地新增条数';
COMMENT ON COLUMN memos_sync_log.updated IS '本地更新条数';
COMMENT ON COLUMN memos_sync_log.marked_deleted IS '标记远端已删条数';
COMMENT ON COLUMN memos_sync_log.errors IS '拉取/写库失败条数';
COMMENT ON COLUMN memos_sync_log.duration_ms IS '同步耗时(毫秒)';
COMMENT ON COLUMN memos_sync_log.error_message IS '失败原因(status=failed 时)';
COMMENT ON COLUMN memos_sync_log.create_time IS '同步开始时间(记录生成时间)';
CREATE INDEX IF NOT EXISTS idx_memos_sync_log_create_time ON memos_sync_log (create_time);
-- 冲突计数：本次同步检出双向变更待裁决的条数
ALTER TABLE memos_sync_log ADD COLUMN IF NOT EXISTS conflicts INT NOT NULL DEFAULT 0;
COMMENT ON COLUMN memos_sync_log.conflicts IS '冲突待裁决条数(双向变更,自动同步跳过)';

-- sys_ai_usage 扩展：关联供应商与模型类型，便于按类型/供应商统计
ALTER TABLE sys_ai_usage ADD COLUMN IF NOT EXISTS provider_id BIGINT;
ALTER TABLE sys_ai_usage ADD COLUMN IF NOT EXISTS model_type VARCHAR(32);
COMMENT ON COLUMN sys_ai_usage.provider_id IS '供应商ID(引用 sys_ai_provider.id,自带key为NULL)';
COMMENT ON COLUMN sys_ai_usage.model_type IS '模型类型: TEXT/IMAGE/...(自带key默认TEXT)';
CREATE INDEX IF NOT EXISTS idx_sys_ai_usage_provider ON sys_ai_usage (provider_id);
CREATE INDEX IF NOT EXISTS idx_sys_ai_usage_model_type ON sys_ai_usage (model_type);


-- ===== AI 聊天模块 =====
-- 向量存 ai_knowledge_chunk.embedding(TEXT, JSON 数组文本 [v1,v2,...])，纯 Java 内存余弦检索，无 pgvector 依赖。

-- AI 人设表（预设 system prompt，聊天时快捷选择）
CREATE TABLE IF NOT EXISTS ai_persona (
    id            BIGSERIAL PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    system_prompt TEXT NOT NULL,
    description   VARCHAR(500),
    enabled       SMALLINT NOT NULL DEFAULT 1,
    sort_order    INT NOT NULL DEFAULT 0,
    built_in      SMALLINT NOT NULL DEFAULT 0,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted       SMALLINT DEFAULT 0
);
COMMENT ON TABLE  ai_persona IS 'AI 人设表(预设 system prompt)';
COMMENT ON COLUMN ai_persona.id IS '主键';
COMMENT ON COLUMN ai_persona.name IS '人设名称(如 通用助手/程序员)';
COMMENT ON COLUMN ai_persona.system_prompt IS '系统提示词(注入 LLM messages[0].role=system)';
COMMENT ON COLUMN ai_persona.description IS '描述说明';
COMMENT ON COLUMN ai_persona.enabled IS '是否启用: 0禁用 1启用';
COMMENT ON COLUMN ai_persona.sort_order IS '排序';
COMMENT ON COLUMN ai_persona.built_in IS '是否内置: 0否 1是(不可删,可恢复默认)';
COMMENT ON COLUMN ai_persona.create_time IS '创建时间';
COMMENT ON COLUMN ai_persona.update_time IS '更新时间';
COMMENT ON COLUMN ai_persona.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_ai_persona_enabled ON ai_persona (enabled, sort_order);

-- AI 聊天会话表（一个会话=多轮消息，主体按账号/IP区分）
CREATE TABLE IF NOT EXISTS ai_chat_session (
    id           BIGSERIAL PRIMARY KEY,
    title         VARCHAR(200),
    persona_id    BIGINT,
    kb_id         BIGINT,
    subject_type  VARCHAR(16) NOT NULL,
    subject_id    VARCHAR(64) NOT NULL,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted       SMALLINT DEFAULT 0
);
COMMENT ON TABLE  ai_chat_session IS 'AI 聊天会话表(多轮对话容器)';
COMMENT ON COLUMN ai_chat_session.id IS '主键';
COMMENT ON COLUMN ai_chat_session.title IS '会话标题(取首条用户消息截断或LLM生成)';
COMMENT ON COLUMN ai_chat_session.persona_id IS '关联人设ID(引用 ai_persona.id,可空)';
COMMENT ON COLUMN ai_chat_session.kb_id IS '关联知识库ID(引用 ai_knowledge_base.id,可空,启用RAG)';
COMMENT ON COLUMN ai_chat_session.subject_type IS '主体类型: account/ip';
COMMENT ON COLUMN ai_chat_session.subject_id IS '主体ID: userId 或 IP';
COMMENT ON COLUMN ai_chat_session.create_time IS '创建时间';
COMMENT ON COLUMN ai_chat_session.update_time IS '更新时间(最近一轮消息时间)';
COMMENT ON COLUMN ai_chat_session.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_ai_chat_session_subject ON ai_chat_session (subject_type, subject_id, update_time DESC);

-- AI 聊天消息表（会话内逐条 user/assistant 消息）
CREATE TABLE IF NOT EXISTS ai_chat_message (
    id           BIGSERIAL PRIMARY KEY,
    session_id   BIGINT NOT NULL,
    role          VARCHAR(16) NOT NULL,
    content       TEXT NOT NULL,
    tokens        INT DEFAULT 0,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  ai_chat_message IS 'AI 聊天消息表(会话内逐条消息)';
COMMENT ON COLUMN ai_chat_message.id IS '主键';
COMMENT ON COLUMN ai_chat_message.session_id IS '会话ID(引用 ai_chat_session.id)';
COMMENT ON COLUMN ai_chat_message.role IS '角色: system/user/assistant';
COMMENT ON COLUMN ai_chat_message.content IS '消息内容';
COMMENT ON COLUMN ai_chat_message.tokens IS '该条消息token数(可空)';
COMMENT ON COLUMN ai_chat_message.create_time IS '创建时间';
CREATE INDEX IF NOT EXISTS idx_ai_chat_message_session ON ai_chat_message (session_id, create_time ASC);

-- ai_chat_message 扩展：工具调用产物（图片/音频）附件，聊天 function calling 生成后挂在 assistant 消息上
ALTER TABLE ai_chat_message ADD COLUMN IF NOT EXISTS attachment_type VARCHAR(16);
ALTER TABLE ai_chat_message ADD COLUMN IF NOT EXISTS attachment_file_id BIGINT;
COMMENT ON COLUMN ai_chat_message.attachment_type IS '附件类型: image/audio (NULL=纯文本消息)';
COMMENT ON COLUMN ai_chat_message.attachment_file_id IS '附件文件ID(引用 sys_file.id)';
-- ai_chat_message 扩展：RAG 引用来源（回答实际召回并注入的资料，JSON 数组文本 [{source,key,title,url,score}]）
ALTER TABLE ai_chat_message ADD COLUMN IF NOT EXISTS rag_refs TEXT;
COMMENT ON COLUMN ai_chat_message.rag_refs IS 'RAG引用来源(JSON数组文本),assistant消息落库,前端气泡渲染参考链接';

-- AI 聊天反馈表（回复质量评分：👍有用/👎没用，数据飞轮评估集原料，期4 复盘/回归用）
CREATE TABLE IF NOT EXISTS rag_feedback (
    id            BIGSERIAL PRIMARY KEY,
    message_id    BIGINT NOT NULL,
    value         SMALLINT NOT NULL,
    comment       VARCHAR(500),
    subject_type  VARCHAR(16) NOT NULL,
    subject_id    VARCHAR(64) NOT NULL,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  rag_feedback IS 'AI 聊天回复反馈表(?/?)';
COMMENT ON COLUMN rag_feedback.message_id IS '被评价消息ID(引用 ai_chat_message.id)';
COMMENT ON COLUMN rag_feedback.value IS '评价: 1有用 -1没用';
COMMENT ON COLUMN rag_feedback.comment IS '用户可选补充说明';
COMMENT ON COLUMN rag_feedback.subject_type IS '主体类型: account/ip';
COMMENT ON COLUMN rag_feedback.subject_id IS '主体ID: userId 或 IP';
COMMENT ON COLUMN rag_feedback.create_time IS '创建时间';
COMMENT ON COLUMN rag_feedback.update_time IS '更新时间';
CREATE INDEX IF NOT EXISTS idx_rag_feedback_message ON rag_feedback (message_id);
CREATE INDEX IF NOT EXISTS idx_rag_feedback_subject ON rag_feedback (subject_type, subject_id);

-- AI RAG 评估集（golden set：查询 + 期望命中的来源 key，数据飞轮离线回归跑分用）
-- 来源 key 格式与检索管线一致：memos:{noteId} / kb:{chunkId}
CREATE TABLE IF NOT EXISTS rag_eval_case (
    id               BIGSERIAL PRIMARY KEY,
    query            TEXT NOT NULL,
    kb_id            BIGINT,
    expected_sources TEXT NOT NULL,
    note             VARCHAR(500),
    create_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  rag_eval_case IS 'AI RAG 评估集(golden set, 查询+期望命中来源)';
COMMENT ON COLUMN rag_eval_case.query IS '用户问题(golden, 与线上同样的提问)';
COMMENT ON COLUMN rag_eval_case.kb_id IS '关联知识库ID(可空,空=仅备忘笔记源)';
COMMENT ON COLUMN rag_eval_case.expected_sources IS '期望命中的来源key(JSON数组文本, 如 ["memos:12","kb:3"])';
COMMENT ON COLUMN rag_eval_case.note IS '备注(为什么期望这些来源/问题背景)';

-- AI RAG 评估候选用例（自动采集待确认：从"被点赞且带 RAG 引用"的回答生成，勾选确认后转入 rag_eval_case）
CREATE TABLE IF NOT EXISTS rag_eval_case_draft (
    id                BIGSERIAL PRIMARY KEY,
    query             TEXT NOT NULL,
    kb_id             BIGINT,
    expected_sources  TEXT NOT NULL,
    note              VARCHAR(500),
    source_message_id BIGINT NOT NULL,
    create_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  rag_eval_case_draft IS 'AI RAG 评估候选用例(自动采集待确认, 确认后转 rag_eval_case)';
COMMENT ON COLUMN rag_eval_case_draft.query IS '用户问题(取自该回答对应的最近一条 user 消息)';
COMMENT ON COLUMN rag_eval_case_draft.kb_id IS '推断关联知识库ID(期望来源全为同一 KB 的 chunk 时自动填, 否则空待人工确认)';
COMMENT ON COLUMN rag_eval_case_draft.expected_sources IS '期望命中的来源key(JSON数组文本, 由该回答 rag_refs 转换)';
COMMENT ON COLUMN rag_eval_case_draft.note IS '备注(自动采集来源说明)';
COMMENT ON COLUMN rag_eval_case_draft.source_message_id IS '来源 assistant 消息ID(去重用, 引用 ai_chat_message.id)';
CREATE UNIQUE INDEX IF NOT EXISTS idx_rag_eval_case_draft_msg ON rag_eval_case_draft (source_message_id);

-- AI RAG 跑分结果（一次 run 对每个 case 记一条，供回归对比防改坏）
CREATE TABLE IF NOT EXISTS rag_eval_result (
    id          BIGSERIAL PRIMARY KEY,
    run_id      VARCHAR(40) NOT NULL,
    case_id     BIGINT NOT NULL,
    query       TEXT NOT NULL,
    top_hits    TEXT,
    pass        SMALLINT NOT NULL,
    recall      DOUBLE PRECISION NOT NULL DEFAULT 0,
    create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  rag_eval_result IS 'AI RAG 跑分结果(按 run_id 批次)';
COMMENT ON COLUMN rag_eval_result.run_id IS '跑分批次ID(R+时间戳+随机)';
COMMENT ON COLUMN rag_eval_result.case_id IS '评估用例ID(引用 rag_eval_case.id)';
COMMENT ON COLUMN rag_eval_result.query IS '该用例问题快照';
COMMENT ON COLUMN rag_eval_result.top_hits IS '检索 top-k 命中(JSON数组 [{source,title,url,score}])';
COMMENT ON COLUMN rag_eval_result.pass IS '是否命中期望来源: 1是 0否';
COMMENT ON COLUMN rag_eval_result.recall IS '期望来源召回率(命中数/期望数)';
CREATE INDEX IF NOT EXISTS idx_rag_eval_result_run ON rag_eval_result (run_id, create_time DESC);
-- 跑分模式：retrieval=纯检索 / full=完整管线（含改写/重排/loop），区分两种口径防回归对比错位
ALTER TABLE rag_eval_result ADD COLUMN IF NOT EXISTS mode VARCHAR(16);
COMMENT ON COLUMN rag_eval_result.mode IS '跑分模式: retrieval=纯检索路径 / full=完整管线(含改写/重排/loop)';


-- AI 长期记忆表（定期整理会话为事实陈述，按账号，对话时注入 system prompt）
CREATE TABLE IF NOT EXISTS ai_memory (
    id                 BIGSERIAL PRIMARY KEY,
    user_id            BIGINT NOT NULL,
    content            TEXT NOT NULL,
    source_session_id  BIGINT,
    create_time        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted            SMALLINT DEFAULT 0
);
COMMENT ON TABLE  ai_memory IS 'AI 长期记忆表(会话摘要事实陈述,按账号)';
COMMENT ON COLUMN ai_memory.id IS '主键';
COMMENT ON COLUMN ai_memory.user_id IS '用户ID(仅登录用户有长期记忆)';
COMMENT ON COLUMN ai_memory.content IS '记忆内容(LLM整理的事实陈述)';
COMMENT ON COLUMN ai_memory.source_session_id IS '来源会话ID(可空)';
COMMENT ON COLUMN ai_memory.create_time IS '创建时间';
COMMENT ON COLUMN ai_memory.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_ai_memory_user ON ai_memory (user_id, create_time DESC);

-- AI 知识库表（RAG 文档集合，每个 KB 含多个分块）
CREATE TABLE IF NOT EXISTS ai_knowledge_base (
    id                  BIGSERIAL PRIMARY KEY,
    name                VARCHAR(100) NOT NULL,
    description         VARCHAR(500),
    embedding_model_id  BIGINT,
    chunk_count         INT DEFAULT 0,
    create_time         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    deleted             SMALLINT DEFAULT 0
);
COMMENT ON TABLE  ai_knowledge_base IS 'AI 知识库表(RAG文档集合)';
COMMENT ON COLUMN ai_knowledge_base.id IS '主键';
COMMENT ON COLUMN ai_knowledge_base.name IS '知识库名称';
COMMENT ON COLUMN ai_knowledge_base.description IS '描述';
COMMENT ON COLUMN ai_knowledge_base.embedding_model_id IS '向量化模型ID(引用 sys_ai_model.id,EMBEDDING类型)';
COMMENT ON COLUMN ai_knowledge_base.chunk_count IS '分块数(冗余计数)';
COMMENT ON COLUMN ai_knowledge_base.create_time IS '创建时间';
COMMENT ON COLUMN ai_knowledge_base.update_time IS '更新时间';
COMMENT ON COLUMN ai_knowledge_base.deleted IS '逻辑删除: 0未删 1已删';

-- AI 知识库分块表（文档分块+向量，embedding 存 JSON 数组文本，纯 Java 内存余弦检索）
CREATE TABLE IF NOT EXISTS ai_knowledge_chunk (
    id           BIGSERIAL PRIMARY KEY,
    kb_id        BIGINT NOT NULL,
    chunk_text   TEXT NOT NULL,
    chunk_index  INT NOT NULL DEFAULT 0,
    token_count  INT DEFAULT 0,
    source_name  VARCHAR(255),
    embedding    TEXT,
    create_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  ai_knowledge_chunk IS 'AI 知识库分块表(文档分块+向量)';
COMMENT ON COLUMN ai_knowledge_chunk.id IS '主键';
COMMENT ON COLUMN ai_knowledge_chunk.kb_id IS '知识库ID(引用 ai_knowledge_base.id)';
COMMENT ON COLUMN ai_knowledge_chunk.chunk_text IS '分块文本';
COMMENT ON COLUMN ai_knowledge_chunk.chunk_index IS '分块序号(同KB内从0)';
COMMENT ON COLUMN ai_knowledge_chunk.token_count IS '分块token估算';
COMMENT ON COLUMN ai_knowledge_chunk.source_name IS '来源文档名(可空)';
COMMENT ON COLUMN ai_knowledge_chunk.embedding IS '向量(JSON数组文本 [v1,v2,...]),纯Java内存余弦检索,默认查询不加载';
COMMENT ON COLUMN ai_knowledge_chunk.create_time IS '创建时间';
CREATE INDEX IF NOT EXISTS idx_ai_knowledge_chunk_kb ON ai_knowledge_chunk (kb_id, chunk_index);
-- 幂等：已存在的表补 embedding 列
ALTER TABLE ai_knowledge_chunk ADD COLUMN IF NOT EXISTS embedding TEXT;

-- 内置人设种子（幂等）
INSERT INTO ai_persona (name, system_prompt, description, enabled, sort_order, built_in, create_time, update_time)
SELECT '通用助手', '你是一个友好、博学的助手。请用简洁清晰的中文回答用户问题。', '默认通用对话助手', 1, 0, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM ai_persona WHERE built_in = 1);
INSERT INTO ai_persona (name, system_prompt, description, enabled, sort_order, built_in, create_time, update_time)
SELECT '程序员', '你是一位资深全栈工程师，精通 Java、Vue、TypeScript、数据库与系统设计。回答技术问题时给出准确、可落地的方案与代码示例，指出潜在坑点。', '技术问答助手', 1, 1, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM ai_persona WHERE name = '程序员' AND built_in = 1);
INSERT INTO ai_persona (name, system_prompt, description, enabled, sort_order, built_in, create_time, update_time)
SELECT '写作助手', '你是一位优秀的写作搭档，擅长润色、改写、构思大纲与生成多平台文案。根据用户需求提供多种风格的文本，并简要说明取舍。', '写作与文案助手', 1, 2, 1, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM ai_persona WHERE name = '写作助手' AND built_in = 1);

-- ============================================================
-- 统一 AI 任务历史表（文案/图片/视频/TTS 四类任务共用，task_type 鉴别）
-- 历史遗留：早期分表 sys_ai_chat_record/sys_ai_image_task/sys_ai_video_task/tts_record
-- 已整体统一到本表，schema 不再建旧表；新写入与查询全部走 ai_task
-- ============================================================
CREATE TABLE IF NOT EXISTS ai_task (
    id            BIGSERIAL PRIMARY KEY,
    task_type     VARCHAR(16) NOT NULL,
    subject_type  VARCHAR(16),
    subject_id    VARCHAR(64),
    provider_id   BIGINT,
    model         VARCHAR(100),
    prompt        TEXT NOT NULL,
    result        TEXT,
    status        VARCHAR(16) NOT NULL DEFAULT 'success',
    error_msg     TEXT,
    file_id       BIGINT,
    file_data     BYTEA,
    file_size     BIGINT,
    audio_format  VARCHAR(16),
    extra         JSONB DEFAULT '{}',
    request_time  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    response_time TIMESTAMP,
    duration_ms   BIGINT,
    deleted       SMALLINT DEFAULT 0,
    create_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  ai_task IS '统一AI任务历史(文案/图片/视频/TTS)';
COMMENT ON COLUMN ai_task.task_type IS '任务类型: text/image/video/tts';
COMMENT ON COLUMN ai_task.subject_type IS '主体类型: account/ip';
COMMENT ON COLUMN ai_task.subject_id IS '主体ID: userId或IP或operator';
COMMENT ON COLUMN ai_task.provider_id IS '供应商ID';
COMMENT ON COLUMN ai_task.model IS '模型名';
COMMENT ON COLUMN ai_task.prompt IS '输入提示词/文本';
COMMENT ON COLUMN ai_task.result IS '文本输出(text类型)';
COMMENT ON COLUMN ai_task.status IS '状态: generating/success/completed/failed';
COMMENT ON COLUMN ai_task.error_msg IS '失败原因';
COMMENT ON COLUMN ai_task.file_id IS '产物文件ID(引用sys_file, image/video)';
COMMENT ON COLUMN ai_task.file_data IS '内联二进制(tts音频, 兼容旧逻辑)';
COMMENT ON COLUMN ai_task.file_size IS '产物文件大小(字节)';
COMMENT ON COLUMN ai_task.audio_format IS '音频格式: mp3/wav (tts类型)';
COMMENT ON COLUMN ai_task.extra IS '类型专属参数JSON: voice/rate/pitch/volume/size/ratio/duration/width/height/video_id等';
COMMENT ON COLUMN ai_task.request_time IS '请求时间';
COMMENT ON COLUMN ai_task.response_time IS '返回时间';
COMMENT ON COLUMN ai_task.duration_ms IS '耗时(毫秒)';
COMMENT ON COLUMN ai_task.deleted IS '逻辑删除: 0未删 1已删';
CREATE INDEX IF NOT EXISTS idx_ai_task_type_subject ON ai_task (task_type, subject_type, subject_id, request_time DESC);
CREATE INDEX IF NOT EXISTS idx_ai_task_request_time ON ai_task (request_time DESC);

-- ============================================================
-- 虚拟商品下单核销 + 卡密自动交付系统（独立 shop 模块）
-- 学习「下单→支付→交付→核销」全流程搭建，登录下单，游客可浏览商品
-- 状态机：待支付0 →(admin标已支付)→ 已交付1 →(兑换/登记核销)→ 已核销2；待支付0 →(admin取消)→ 已取消3
-- ============================================================

-- 商品表
CREATE TABLE IF NOT EXISTS shop_product (
    id            BIGSERIAL PRIMARY KEY,
    name          VARCHAR(128)    NOT NULL,
    icon          VARCHAR(500)    DEFAULT '',
    description   TEXT,
    price         NUMERIC(12,2)   NOT NULL DEFAULT 0,
    status        SMALLINT        NOT NULL DEFAULT 1,
    content_text  TEXT,
    content_image VARCHAR(500),
    create_time   TIMESTAMP       DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP       DEFAULT CURRENT_TIMESTAMP
);
-- 存量表补列（兑换后交付内容：文本如链接 / 图片）
ALTER TABLE shop_product ADD COLUMN IF NOT EXISTS content_text  TEXT;
ALTER TABLE shop_product ADD COLUMN IF NOT EXISTS content_image VARCHAR(500);
COMMENT ON TABLE  shop_product IS '虚拟商品表';
COMMENT ON COLUMN shop_product.id IS '主键';
COMMENT ON COLUMN shop_product.name IS '商品名';
COMMENT ON COLUMN shop_product.icon IS '图标URL';
COMMENT ON COLUMN shop_product.description IS '商品描述';
COMMENT ON COLUMN shop_product.price IS '单价';
COMMENT ON COLUMN shop_product.status IS '状态: 1上架 0下架';
COMMENT ON COLUMN shop_product.content_text IS '兑换后展示的文本内容(如链接地址)，核销前不对游客暴露';
COMMENT ON COLUMN shop_product.content_image IS '兑换后展示的图片URL，核销前不对游客暴露';
COMMENT ON COLUMN shop_product.create_time IS '创建时间';
COMMENT ON COLUMN shop_product.update_time IS '更新时间';

CREATE INDEX IF NOT EXISTS idx_shop_product_status ON shop_product (status);

-- 卡密钥表（库存池，下单交付时原子取一条未售）
-- 卡号全局唯一：核销/交付均以 card_no 为对外标识，跨商品重卡会造成核销歧义（LIMIT 1 捡错行）。
CREATE TABLE IF NOT EXISTS shop_card_key (
    id          BIGSERIAL PRIMARY KEY,
    product_id  BIGINT      NOT NULL,
    card_no     VARCHAR(255) NOT NULL,
    status      SMALLINT    NOT NULL DEFAULT 0,
    order_id    BIGINT,
    create_time TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (card_no)
);
-- 旧组合唯一 (product_id, card_no) 迁移为全局唯一：幂等，防既有库带旧约束启动后写入冲突
ALTER TABLE shop_card_key DROP CONSTRAINT IF EXISTS shop_card_key_product_id_card_no_key;
-- 全局唯一约束已由表定义 UNIQUE (card_no) 保证（见上），此处不再重复 ADD（PG 无 ADD CONSTRAINT IF NOT EXISTS）
COMMENT ON TABLE  shop_card_key IS '卡密钥库存池';
COMMENT ON COLUMN shop_card_key.id IS '主键';
COMMENT ON COLUMN shop_card_key.product_id IS '商品ID';
COMMENT ON COLUMN shop_card_key.card_no IS '卡密钥值(核心交付物)';
COMMENT ON COLUMN shop_card_key.status IS '状态: 0未售 1已售已交付 2已核销';
COMMENT ON COLUMN shop_card_key.order_id IS '售出后绑定的订单ID';
COMMENT ON COLUMN shop_card_key.create_time IS '导入时间';
COMMENT ON COLUMN shop_card_key.product_id IS '商品ID';

CREATE INDEX IF NOT EXISTS idx_shop_card_key_product ON shop_card_key (product_id, status);
CREATE INDEX IF NOT EXISTS idx_shop_card_key_order ON shop_card_key (order_id);

-- 订单表
CREATE TABLE IF NOT EXISTS shop_order (
    id           BIGSERIAL PRIMARY KEY,
    order_no     VARCHAR(32)    NOT NULL,
    user_id      BIGINT         NOT NULL,
    buyer_email  VARCHAR(255)   NOT NULL,
    product_id   BIGINT         NOT NULL,
    amount       NUMERIC(12,2)  NOT NULL DEFAULT 0,
    status       SMALLINT       NOT NULL DEFAULT 0,
    card_key_id  BIGINT,
    paid_at      TIMESTAMP,
    create_time  TIMESTAMP      DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP      DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  shop_order IS '订单表';
COMMENT ON COLUMN shop_order.id IS '主键';
COMMENT ON COLUMN shop_order.order_no IS '订单号(展示用，插入前生成,格式SO+时间戳+随机)';
COMMENT ON COLUMN shop_order.user_id IS '下单用户ID';
COMMENT ON COLUMN shop_order.buyer_email IS '下单时填写的买家邮箱(交付主渠道)';
COMMENT ON COLUMN shop_order.product_id IS '商品ID';
COMMENT ON COLUMN shop_order.amount IS '订单金额';
COMMENT ON COLUMN shop_order.status IS '状态: 0待支付 1已交付 2已核销 3已取消';
COMMENT ON COLUMN shop_order.card_key_id IS '交付的卡密钥ID';
COMMENT ON COLUMN shop_order.paid_at IS '交付时间(标已支付时刻)';
COMMENT ON COLUMN shop_order.create_time IS '下单时间';
COMMENT ON COLUMN shop_order.update_time IS '更新时间';

CREATE INDEX IF NOT EXISTS idx_shop_order_user ON shop_order (user_id, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_shop_order_status ON shop_order (status);

-- 兑换/核销单据表（买家前台兑换 或 后台兜底登记，含所得说明）
CREATE TABLE IF NOT EXISTS shop_consume (
    id            BIGSERIAL PRIMARY KEY,
    order_id      BIGINT      NOT NULL,
    card_key_id   BIGINT      NOT NULL,
    exchange_note VARCHAR(512) DEFAULT '',
    operator_id   BIGINT,
    create_time   TIMESTAMP   DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  shop_consume IS '兑换核销单据表';
COMMENT ON COLUMN shop_consume.id IS '主键';
COMMENT ON COLUMN shop_consume.order_id IS '订单ID';
COMMENT ON COLUMN shop_consume.card_key_id IS '卡密钥ID';
COMMENT ON COLUMN shop_consume.exchange_note IS '兑换所得说明(买家前台填 或 后台登记填)';
COMMENT ON COLUMN shop_consume.operator_id IS '登记人ID(前台兑换为买家, 后台登记为admin)';
COMMENT ON COLUMN shop_consume.create_time IS '核销时间';

CREATE INDEX IF NOT EXISTS idx_shop_consume_order ON shop_consume (order_id);
CREATE INDEX IF NOT EXISTS idx_shop_consume_card ON shop_consume (card_key_id);

-- ===== 书签管理（站主个人收藏池 + 游客公开浏览）=====
-- 站主(管理员)独享收藏，无 owner 维度；公开书签游客只读浏览，失效书签游客页隐藏。
CREATE TABLE IF NOT EXISTS bookmark_category (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(50) NOT NULL,
    sort_order  INT DEFAULT 0,
    create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  bookmark_category IS '书签自定义分类表(默认虚拟分组:全部/公开/私有/失效/未分类 不入表)';
COMMENT ON COLUMN bookmark_category.id IS '主键';
COMMENT ON COLUMN bookmark_category.name IS '分类名';
COMMENT ON COLUMN bookmark_category.sort_order IS '排序权重(越小越靠前,拖拽排序)';
COMMENT ON COLUMN bookmark_category.create_time IS '创建时间';
COMMENT ON COLUMN bookmark_category.update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS bookmark (
    id               BIGSERIAL PRIMARY KEY,
    url              VARCHAR(2000) NOT NULL,
    title            VARCHAR(300),
    summary          VARCHAR(500),
    note             TEXT,
    category_id      BIGINT,
    is_public        SMALLINT DEFAULT 0,
    is_valid         SMALLINT,
    is_pinned        SMALLINT DEFAULT 0,
    valid_checked_at TIMESTAMP,
    summary_status   SMALLINT DEFAULT 0,
    check_status     SMALLINT DEFAULT 0,
    create_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    update_time      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
-- 为历史库补列（mode=always 首次启动自动执行，幂等；须在 COMMENT ON COLUMN 前）
ALTER TABLE bookmark ADD COLUMN IF NOT EXISTS summary_status SMALLINT DEFAULT 0;
ALTER TABLE bookmark ADD COLUMN IF NOT EXISTS check_status SMALLINT DEFAULT 0;
ALTER TABLE bookmark ADD COLUMN IF NOT EXISTS is_secret SMALLINT DEFAULT 0;
COMMENT ON TABLE  bookmark IS '书签表(站主收藏,公开书签游客可浏览)';
COMMENT ON COLUMN bookmark.id IS '主键';
COMMENT ON COLUMN bookmark.url IS '收藏网址(业务层补齐scheme并查重,无DB唯一约束)';
COMMENT ON COLUMN bookmark.title IS '标题(新增时抓取,可手动改)';
COMMENT ON COLUMN bookmark.summary IS 'AI简介或手动编辑(20-60字,空=未生成可刷新)';
COMMENT ON COLUMN bookmark.note IS '备注(可搜索)';
COMMENT ON COLUMN bookmark.category_id IS '分类ID(null=未分类)';
COMMENT ON COLUMN bookmark.is_public IS '是否公开: 0私有 1公开';
COMMENT ON COLUMN bookmark.is_secret IS '是否密藏: 1是(仅token链接可达,所有公开/管理页排除) 0否';
COMMENT ON COLUMN bookmark.is_valid IS '链接有效性: 1正常 0失效 NULL未检测';
COMMENT ON COLUMN bookmark.is_pinned IS '是否置顶: 0否 1是(优先排序)';
COMMENT ON COLUMN bookmark.valid_checked_at IS '上次链接检测时间';
COMMENT ON COLUMN bookmark.summary_status IS 'AI简介生成状态: 0未生成 1生成中 2成功 3失败';
COMMENT ON COLUMN bookmark.check_status IS '链接检测状态: 0未检测 1检测中 2已完成';
COMMENT ON COLUMN bookmark.create_time IS '创建时间';
COMMENT ON COLUMN bookmark.update_time IS '更新时间';
CREATE INDEX IF NOT EXISTS idx_bookmark_category ON bookmark (category_id);
CREATE INDEX IF NOT EXISTS idx_bookmark_public ON bookmark (is_public, is_valid);
-- 书签搜索 title/summary/note 走 LIKE '%kw%'，pg_trgm GIN 索引避免全表扫（pg_trgm 已在备忘段建立）
CREATE INDEX IF NOT EXISTS idx_bookmark_text_trgm ON bookmark USING gin ((coalesce(title,'') || ' ' || coalesce(summary,'') || ' ' || coalesce(note,'')) gin_trgm_ops);

-- ===== 定时任务中心（03） =====
CREATE TABLE IF NOT EXISTS scheduled_task (
    id           BIGSERIAL PRIMARY KEY,
    name         VARCHAR(128) NOT NULL,
    type         VARCHAR(32)  NOT NULL,
    cron         VARCHAR(64)  NOT NULL,
    payload      TEXT,
    enabled      SMALLINT     DEFAULT 1,
    last_run     TIMESTAMP,
    next_run     TIMESTAMP,
    status       VARCHAR(32)  DEFAULT 'idle',
    error_msg    TEXT,
    deleted      SMALLINT     DEFAULT 0,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  scheduled_task IS '定时任务：AI模板/网页抓取/简报邮件';
COMMENT ON COLUMN scheduled_task.type IS 'AI_TEMPLATE / FETCH_URL / REPORT';
COMMENT ON COLUMN scheduled_task.payload IS '动作参数JSON';
COMMENT ON COLUMN scheduled_task.next_run IS '下次执行时间(调度器据此扫描)';

CREATE TABLE IF NOT EXISTS scheduled_task_log (
    id           BIGSERIAL PRIMARY KEY,
    task_id      BIGINT       NOT NULL,
    status       VARCHAR(32)  NOT NULL,
    output       TEXT,
    error_msg    TEXT,
    duration_ms  BIGINT,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  scheduled_task_log IS '定时任务执行历史';
CREATE INDEX IF NOT EXISTS idx_scheduled_task_log_task ON scheduled_task_log (task_id, create_time);

-- ===== 海螺收藏 / 分享（05） =====
CREATE TABLE IF NOT EXISTS conch_favorite (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    answer_id    BIGINT       NOT NULL,
    remark       VARCHAR(200),
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    deleted      SMALLINT     DEFAULT 0
);
COMMENT ON TABLE  conch_favorite IS '海螺收藏（用户沉淀占卜结果）';
CREATE INDEX IF NOT EXISTS idx_conch_favorite_user ON conch_favorite (user_id, create_time DESC);

CREATE TABLE IF NOT EXISTS conch_share (
    id           BIGSERIAL PRIMARY KEY,
    token        VARCHAR(32)  NOT NULL,
    answer_id    BIGINT       NOT NULL,
    expire_at    TIMESTAMP    NOT NULL,
    views        INT          DEFAULT 0,
    max_views    INT          DEFAULT 100,
    created_by   BIGINT,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  conch_share IS '海螺分享令牌（限时限次公开只读）';
CREATE UNIQUE INDEX IF NOT EXISTS idx_conch_share_token ON conch_share (token);

-- ===== TTS 播放列表（06） =====
CREATE TABLE IF NOT EXISTS tts_playlist (
    id          BIGSERIAL PRIMARY KEY,
    title       VARCHAR(200) NOT NULL,
    user_id     BIGINT       NOT NULL,
    create_time TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    deleted     SMALLINT     DEFAULT 0
);
COMMENT ON TABLE tts_playlist IS 'TTS 批量合成播放列表（个人播客雏形）';
CREATE INDEX IF NOT EXISTS idx_tts_playlist_user ON tts_playlist (user_id, create_time DESC);

CREATE TABLE IF NOT EXISTS tts_track (
    id           BIGSERIAL PRIMARY KEY,
    playlist_id  BIGINT       NOT NULL,
    title        VARCHAR(500),
    file_id      BIGINT       NOT NULL,
    sort_order   INT          DEFAULT 0,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    deleted      SMALLINT     DEFAULT 0
);
COMMENT ON TABLE tts_track IS 'TTS 播放列表音轨（每段文本对应一个合成音频）';
CREATE INDEX IF NOT EXISTS idx_tts_track_playlist ON tts_track (playlist_id, sort_order);

-- ===== 周报 Agent（07） =====
CREATE TABLE IF NOT EXISTS weekly_record (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    content      TEXT         NOT NULL,
    record_date  DATE         NOT NULL DEFAULT CURRENT_DATE,
    deleted      SMALLINT     DEFAULT 0,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  weekly_record IS '周报工作速记（用户随手提交的当日工作内容）';
COMMENT ON COLUMN weekly_record.record_date IS '工作归属日期（默认提交当天）';
CREATE INDEX IF NOT EXISTS idx_weekly_record_user_date ON weekly_record (user_id, record_date);

CREATE TABLE IF NOT EXISTS weekly_report (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT       NOT NULL,
    week_key      VARCHAR(10)  NOT NULL,
    title         VARCHAR(200),
    content       TEXT,
    record_count  INT          DEFAULT 0,
    status        VARCHAR(16)  NOT NULL DEFAULT 'generated',
    generate_type VARCHAR(8)   NOT NULL DEFAULT 'AUTO',
    model_id      BIGINT,
    error_msg     VARCHAR(1000),
    deleted       SMALLINT     DEFAULT 0,
    create_time   TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    update_time   TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE  weekly_report IS '周报（每周由 LLM 汇总 weekly_record 生成）';
COMMENT ON COLUMN weekly_report.week_key IS 'ISO 周标识，如 2026-W36（与 user_id 联合唯一，重复生成覆盖）';
COMMENT ON COLUMN weekly_report.status IS 'generated / failed';
COMMENT ON COLUMN weekly_report.generate_type IS 'AUTO=定时任务 / MANUAL=手动触发';
CREATE UNIQUE INDEX IF NOT EXISTS uk_weekly_report_user_week ON weekly_report (user_id, week_key);
