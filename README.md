# 黑马点评（hm-dianping）

本地生活类 **点评 / 笔记 / 商户 / 秒杀优惠券** 全栈练手项目：移动端 H5 经 Nginx 反向代理访问 Spring Boot 后端，并集成 **RAG + 大模型** 的智能推荐与帮写笔记能力。

## 技术栈

| 层级 | 技术 |
|------|------|
| 后端 | Java 17、Spring Boot 3.x、MyBatis-Plus、Spring WebFlux（流式响应） |
| 数据 | MySQL、Redis / Redisson、MongoDB（对话记忆） |
| 消息 | Apache RocketMQ（异步下单等） |
| AI | LangChain4j、通义千问（DashScope）、Pinecone 向量库、Easy RAG |
| 前端 | Vue 2、Element UI、Nginx 静态站点 + `/api` 代理 |

## 核心能力（概要）

- 用户、商户、笔记、关注、点赞等业务接口与鉴权（拦截器 + Token）。
- 优惠券秒杀：Redis + Lua 等控制库存与一人一单，订单异步落库（RocketMQ）。
- **智能客服**：基于店铺向量检索的 RAG 对话（`/chat`），流式输出。
- **AI 帮写**：发笔记场景下按标题或「商户 + 多维度打分」生成正文草稿（`/helper`）。
- 可选启动时向 Pinecone 导入商户文本，便于检索增强。

## 运行提示（本地）

1. 准备 MySQL、Redis、RocketMQ NameServer、（按需）MongoDB、Pinecone 与 DashScope API Key。
2. 修改 `src/main/resources/application.yaml` 中连接信息与密钥（勿将真实密钥提交到公开仓库）。
3. 后端默认端口 `8081`；H5 由 Nginx 监听 `8080` 并代理 `/api` 至后端。
4. Nginx 需包含 `temp/*` 临时目录（见 `nginx-1.18.0/temp`）。
