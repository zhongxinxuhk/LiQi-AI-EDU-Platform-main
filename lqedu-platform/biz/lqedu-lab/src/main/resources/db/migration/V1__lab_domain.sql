-- P7 实验教学域：实验模板、评测用例、学生提交与成绩 [TD-7.1]
-- 服务独占 lab schema，不跨 schema JOIN；环境运行态委托 lqedu-scheduler 异步执行。

CREATE TABLE lab.lab_template (
  id           UUID PRIMARY KEY,
  code         VARCHAR(100) NOT NULL UNIQUE,
  title        VARCHAR(200) NOT NULL,
  course_code  VARCHAR(100),
  version      VARCHAR(32) NOT NULL DEFAULT '1.0.0',
  description  TEXT,
  image_id     VARCHAR(200) NOT NULL DEFAULT 'jupyter/base-notebook:latest',
  cpu_cores    INTEGER NOT NULL DEFAULT 2 CHECK (cpu_cores > 0),
  memory_mb    INTEGER NOT NULL DEFAULT 2048 CHECK (memory_mb >= 512),
  gpu_count    INTEGER NOT NULL DEFAULT 0 CHECK (gpu_count >= 0),
  ttl_minutes  INTEGER NOT NULL DEFAULT 240 CHECK (ttl_minutes > 0),
  starter_code TEXT,
  enabled      BOOLEAN NOT NULL DEFAULT TRUE,
  created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE lab.lab_test_case (
  id               UUID PRIMARY KEY,
  template_id      UUID NOT NULL REFERENCES lab.lab_template(id) ON DELETE CASCADE,
  name             VARCHAR(160) NOT NULL,
  expected_keyword VARCHAR(200) NOT NULL,
  weight           INTEGER NOT NULL DEFAULT 50 CHECK (weight > 0),
  sort_order       INTEGER NOT NULL DEFAULT 0,
  created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_lab_case_template ON lab.lab_test_case(template_id, sort_order);

CREATE TABLE lab.lab_submission (
  id             UUID PRIMARY KEY,
  template_id    UUID NOT NULL REFERENCES lab.lab_template(id) ON DELETE CASCADE,
  user_id        UUID NOT NULL,
  class_id       UUID,
  job_id         UUID,
  job_status     VARCHAR(32),
  workspace_url  TEXT,
  code_content   TEXT,
  report_summary TEXT,
  status         VARCHAR(32) NOT NULL DEFAULT 'IN_PROGRESS'
                 CHECK (status IN ('IN_PROGRESS','SUBMITTED','GRADED')),
  score          INTEGER,
  max_score      INTEGER NOT NULL DEFAULT 100,
  evaluator      VARCHAR(120),
  feedback       TEXT,
  submitted_at   TIMESTAMP WITH TIME ZONE,
  evaluated_at   TIMESTAMP WITH TIME ZONE,
  created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_lab_submission_user ON lab.lab_submission(user_id, created_at DESC);
CREATE INDEX ix_lab_submission_template ON lab.lab_submission(template_id, created_at DESC);

-- 预置 2 套可运行 AI 教学实验模板及评测用例（Demo 开箱即用）
INSERT INTO lab.lab_template (
  id, code, title, course_code, version, description, image_id, cpu_cores, memory_mb, gpu_count, ttl_minutes, starter_code, enabled
) VALUES (
  '11111111-1111-1111-1111-111111111101',
  'lab-pytorch-linear',
  'PyTorch 张量运算与线性回归实验',
  'AI-101',
  '1.0.0',
  '掌握 PyTorch Tensor 自动求导、MSELoss 损失函数与 SGD 梯度下降训练闭环。',
  'jupyter/base-notebook:latest',
  2, 2048, 0, 240,
  'import torch\n# TODO: 定义线性模型并完成梯度下降训练\n',
  TRUE
);

INSERT INTO lab.lab_template (
  id, code, title, course_code, version, description, image_id, cpu_cores, memory_mb, gpu_count, ttl_minutes, starter_code, enabled
) VALUES (
  '11111111-1111-1111-1111-111111111102',
  'lab-llm-rag-demo',
  '大语言模型检索增强（RAG）基础实训',
  'AI-202',
  '1.0.0',
  '实现文档切块、向量相似度检索与 Prompt 组装，对比检索前后回答准确度。',
  'jupyter/base-notebook:latest',
  2, 4096, 1, 240,
  '# TODO: 构建文本切块与余弦相似度检索函数\n',
  TRUE
);

INSERT INTO lab.lab_test_case (id, template_id, name, expected_keyword, weight, sort_order) VALUES
  ('22222222-2222-2222-2222-222222222101', '11111111-1111-1111-1111-111111111101', '引入 PyTorch 与张量定义', 'torch', 40, 1),
  ('22222222-2222-2222-2222-222222222102', '11111111-1111-1111-1111-111111111101', '实现反向传播 backward', 'backward', 60, 2),
  ('22222222-2222-2222-2222-222222222201', '11111111-1111-1111-1111-111111111102', '实现向量相似度检索', 'embedding', 50, 1),
  ('22222222-2222-2222-2222-222222222202', '11111111-1111-1111-1111-111111111102', '实现上下文 Prompt 组装', 'prompt', 50, 2);
