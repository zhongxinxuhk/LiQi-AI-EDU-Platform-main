-- AI 实训业务：模型服务 / RAG 知识库 / Agent 编排 / 评分引擎
-- 策略：接口预留 + Mock。外部能力（模型 API、向量库、编排引擎、评分 Pod）就绪后切换实现。

-- A. 模型服务（OpenAI 兼容接口 / 国产模型 API 预留）
CREATE TABLE IF NOT EXISTS ai_model_provider (
    id UUID PRIMARY KEY,
    code VARCHAR(80) UNIQUE NOT NULL,
    name VARCHAR(160) NOT NULL,
    base_url VARCHAR(400),
    api_key_ref VARCHAR(200),
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ai_model (
    id UUID PRIMARY KEY,
    provider_id UUID REFERENCES ai_model_provider(id) ON DELETE CASCADE,
    code VARCHAR(80) NOT NULL,
    name VARCHAR(160) NOT NULL,
    max_tokens INTEGER NOT NULL DEFAULT 8192,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (provider_id, code)
);

-- 模型调用审计：记录用户、模型、Token 用量与结果
CREATE TABLE IF NOT EXISTS ai_model_call_log (
    id UUID PRIMARY KEY,
    user_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    provider_id UUID REFERENCES ai_model_provider(id) ON DELETE SET NULL,
    model_id UUID REFERENCES ai_model(id) ON DELETE SET NULL,
    prompt TEXT,
    input_tokens INTEGER NOT NULL DEFAULT 0,
    output_tokens INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL DEFAULT 'SUCCEEDED',
    error TEXT,
    latency_ms INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_call_log_user
    ON ai_model_call_log (user_id, created_at DESC);

-- Prompt 模板库（版本预留：status 归档后新版本走新记录）
CREATE TABLE IF NOT EXISTS ai_prompt_template (
    id UUID PRIMARY KEY,
    code VARCHAR(100) UNIQUE,
    title VARCHAR(200) NOT NULL,
    template TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- B. RAG 知识库（pgvector 预留：embedding_ref 存向量索引引用）
CREATE TABLE IF NOT EXISTS rag_knowledge_base (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    scope VARCHAR(32) NOT NULL DEFAULT 'COURSE',
    course_id UUID REFERENCES edu_course(id) ON DELETE CASCADE,
    owner_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rag_kb_scope
    ON rag_knowledge_base (scope, course_id, status);

CREATE TABLE IF NOT EXISTS rag_document (
    id UUID PRIMARY KEY,
    kb_id UUID NOT NULL REFERENCES rag_knowledge_base(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    chunk_count INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rag_document_kb
    ON rag_document (kb_id, created_at DESC);

-- 分块：embedding_ref 预留向量化结果引用（pgvector/Milvus 接入后填充）
CREATE TABLE IF NOT EXISTS rag_chunk (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES rag_document(id) ON DELETE CASCADE,
    kb_id UUID NOT NULL REFERENCES rag_knowledge_base(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL DEFAULT 0,
    content TEXT NOT NULL,
    embedding_ref VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rag_chunk_kb
    ON rag_chunk (kb_id, document_id, chunk_index);

-- C. Agent 编排（自研流程编排，LangGraph 语义兼容预留：definition 存节点/边 JSON）
CREATE TABLE IF NOT EXISTS ai_agent_flow (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    description TEXT,
    definition TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    course_id UUID REFERENCES edu_course(id) ON DELETE CASCADE,
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ai_agent_run (
    id UUID PRIMARY KEY,
    flow_id UUID NOT NULL REFERENCES ai_agent_flow(id) ON DELETE CASCADE,
    user_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    input TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    output TEXT,
    error TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_agent_run_user
    ON ai_agent_run (user_id, created_at DESC);

-- D. 评分引擎：评分 Job 生命周期（Kubernetes 评分 Pod 预留）
CREATE TABLE IF NOT EXISTS ai_grade_job (
    id UUID PRIMARY KEY,
    submission_id UUID NOT NULL REFERENCES edu_submission(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    spec TEXT,
    result_score NUMERIC(6, 2),
    result_detail TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_grade_job_submission
    ON ai_grade_job (submission_id, created_at DESC);