# **Ruthran RAGHAVAN**

**Chief AI Scientist | Generative AI, Voice AI & Autonomous Systems Architect**
📞 [\+91 996 296 1000](https://wa.me/919962961000)
📧 [ai@hereandnow.co.in](mailto:ai@hereandnow.co.in)
🔗 [LinkedIn](https://www.linkedin.com/in/ruthranraghavan/) | [GitHub](https://github.com/hnai-research/rr-portfolio) | [Portfolio](https://ruthranraghavan.com)

---

## **PROFILE SUMMARY**

Chief AI Scientist with 10+ years of hands-on experience architecting, building, and deploying **production-grade Generative AI systems**, including for **BFSI (Banking, Financial Services & Insurance)** clients where security, compliance, and reliability are non-negotiable. Deep expertise in **LLM development from scratch**, fine-tuning open-source models, **multi-agent architectures**, and **LLM-powered full-stack applications**.

Currently leading a **16-agent AI programme for Bajaj Life's Pre-Sales Platform** and an **AI-first app modernisation for Bajaj General Insurance**, while building **real-time, Indian-language voice AI**. His work ranges from fine-tuning a proprietary finance-domain text-to-speech model to fully self-hosted voice-to-voice agents running on open-weight models.

An expert practitioner of **Claude Code**, using it end-to-end across the SDLC for full-stack development (frontend and backend) and for QA/test engineering. He extends it with custom **hooks and skills** that enforce quality gates, and teaches it at enterprise scale, currently to **500+ practitioners at PwC**.

Specialist in **LangGraph-based agent orchestration**, **LangChain application design**, **MCP server & client development**, and **voice-first AI systems**. Has mastered **agent harness engineering, multi-agent orchestration, and loop engineering** through hands-on work with **OpenClaw** and **Hermes**, and is currently building a proprietary agent harness of his own. Proven ability to self-host large models, design end-to-end AI infrastructure, and ship scalable AI products without reliance on managed cloud abstractions, while also fluent in enterprise low-code/no-code and managed AI platforms such as **Microsoft PowerApps** and **Microsoft Foundry**.

Known for bridging **deep AI research**, **software engineering**, and **DevOps**, delivering autonomous AI systems that are reliable, explainable, and business-ready.

---

## **CORE EXPERTISE**

### **Generative AI & LLM Engineering**

* LLM architecture design & training from scratch
* Fine-tuning & alignment (instruction tuning, adapters, LoRA)
* Open-source LLMs: LLaMA, Mistral, DeepSeek, Kimi, GPT-OSS, Qwen 3.x (incl. MoE), Gemma 4
* Model optimization for latency, cost, and on-prem deployment
* **Local inference on Apple Silicon (MLX)** and **NVIDIA DGX Spark**, with benchmarking harnesses comparing open models across hardware

### **Voice AI & Speech Models**

* **Speech-model fine-tuning:** LoRA fine-tuning of an open-source TTS backbone into a finance-domain, Indian-language voice model, with synthetic data generation, ASR-verified training audio, and held-out evaluation
* **Real-time voice-to-voice agents:** streaming VAD → ASR → tool-calling LLM → TTS over WebSockets, with barge-in, end-of-turn detection, and sentence-level streaming for ~1 s time-to-voice
* **Indian-language voice:** 10–12 Indian languages, Hinglish, and code-mixed speech; Indian number-system (lakh/crore) and finance-text normalisation
* Managed real-time voice (Gemini Live) with server-minted ephemeral tokens and human-approved tool actions
* Porting model inference loops to MLX and fixing decoder-level bugs for long-form speech

### **Claude Code Engineering (Development & QA)**

* Expert-level daily driver of **Claude Code** for production engineering, not just prototyping
* **Frontend development with Claude Code**: React, Angular, Next.js
* **Backend development with Claude Code**: Java, Node.js, Python
* **QA & test engineering with Claude Code**: automated test generation, regression suites, risk-based test design, and structured, traceable test coverage
* **Claude Code hooks & skills:** lint/test-gated commits and pushes, layout-check gates that block publishing, and custom skills that automate end-to-end pipelines
* **Spec-driven development** with GitHub Spec Kit (constitution → spec → plan → tasks)
* Workflow design for agentic coding: plan/review/verify loops, subagent orchestration, and CI-integrated agent tooling

### **AI Agents, Harnesses & Autonomous Systems**

* **Mastery of agent harness engineering, multi-agent orchestration, and loop engineering**, built through deep hands-on work with:
  * **OpenClaw**: open-source, local-first agent harness connecting chat/messaging surfaces to AI coding agents
  * **Hermes** (Nous Research): open-source autonomous agent harness with persistent memory, skill learning, and multi-provider runtime abstraction
* Multi-agent systems using **LangGraph** (parallel, looping, supervisor-agent patterns), **CrewAI**, and **A2A**
* **Loop engineering:** designing the plan → act → observe → reflect cycles that make agents reliable over long-running, multi-step tasks
* **Currently building a proprietary agent harness:** a custom runtime tailored to enterprise memory, tool, and observability requirements not met by off-the-shelf frameworks
* Tool-augmented agents with memory, planning, reflection, and **human-in-the-loop approval for state-changing actions**
* Enterprise-grade AI workflows with failure handling, deterministic fallbacks, & observability
* Agent-based automation for ops, analytics, and decision systems

### **Applied ML for BFSI**

* Lead scoring & prioritisation with gradient boosting (scikit-learn, LightGBM) and probability calibration
* **Bank-style model validation packs:** decile rank-ordering, KS, top-decile capture, cumulative gains, PSI/CSI stability, and model cards
* Explainable outputs: plain-language reason codes guaranteed consistent with model direction
* Reusable ML pipelines: schema registry, config-driven field mapping, provenance, and versioned model bundles

### **MCP (Model Context Protocol)**

* MCP server design for tool, data, and model exposure
* MCP client implementation for agent interoperability
* Secure context routing between models, tools, and services

### **Multimodal & Vision AI**

* Document-understanding agents for invoices, claims, bills, and lab reports, with arithmetic and duplicate checks done in code
* Vision-based motor-damage estimation from photos
* In-browser camera signal processing (rPPG heart-rate estimation)
* Multimodal agents (text \+ voice \+ vision \+ tools)

### **Privacy & Responsible AI**

* Privacy-by-design analytics: PII masking at SDK and server, hashed identifiers, data retention by TTL, right-to-erasure
* AI evaluation sets and prompt gates in CI; red-teaming and guardrails (NeMo Guardrails, Guardrails AI, Presidio)
* LLM output never trusted for money: premiums, totals, and refunds come from deterministic calculators

### **Enterprise AI Platforms & Low-Code Tools**

* **Microsoft PowerApps:** rapid enterprise app delivery for non-technical business teams
* **Microsoft Foundry** (Azure AI Foundry): model deployment, fine-tuning, RAG pipeline configuration, and guardrails implementation for governed enterprise AI

### **Full-Stack AI Development**

* Frontend: React, Angular, Next.js
* Backend: Java (incl. Spring AI, LangChain4j), Node.js, Express, Python (FastAPI)
* Databases: PostgreSQL, SQLite / Cloudflare D1, MongoDB, ChromaDB, pgvector
* Real-time AI interfaces, voice & chat applications, PWAs
* API-first design for AI platforms (OpenAPI 3)

### **DevOps & Infrastructure**

* Advanced Docker-based deployments
* Self-hosted LLM stacks (GPU & CPU, Apple Silicon, DGX Spark)
* CI/CD pipelines for AI systems (GitHub Actions)
* Observability, logging, and monitoring for AI services (Prometheus, Loki, Grafana Alloy, osquery, Langfuse)
* Edge deployment on Cloudflare Workers/Pages, with D1, R2, Workers AI, Access, and Tunnel
* On-prem enterprise targets: OpenShift
* Cloud fundamentals learning path: **AWS & Azure (in progress)**

---

## **PROFESSIONAL EXPERIENCE**

### **Chief AI Scientist**

**HERE AND NOW AI** | 06/2018 – Present

* Serving **BFSI (Banking, Financial Services & Insurance)** clients, including **Canara Bank**, **Bajaj Life**, **Bajaj General Insurance**, and **NPCI (National Payments Corporation of India)**, with secure, compliance-aware AI systems.
* Architected and deployed **180+ autonomous AI agents** across finance, healthcare, education, and manufacturing.
* Adopted **Claude Code** as the core engineering tool across the team, for full-stack feature development (React/Angular/Next.js frontends, Java/Node.js/Python backends) and for QA/test case generation and automation.
* Designed **LangGraph-based multi-agent systems** handling complex enterprise workflows with state, memory, and coordination.
* Mastered **agent harness engineering, multi-agent orchestration, and loop engineering** through hands-on work with **OpenClaw** and **Hermes**; currently building a proprietary agent harness for enterprise-specific memory, tool, and observability requirements.
* Built **LLM-powered applications end-to-end**, from model selection to UI and production deployment.
* Developed **MCP servers and clients** to enable structured tool and context sharing across AI agents.
* Led development of **voice-enabled AI assistants**, integrating speech recognition, LLM reasoning, and speech synthesis.
* Implemented large-scale **RAG systems**, improving retrieval accuracy by 40%+.
* Delivered enterprise AI on **Microsoft PowerApps** and **Microsoft Foundry**, including model deployment, fine-tuning, RAG configuration, and guardrails for governed environments.
* Designed AI automation frameworks reducing operational costs by up to 50%.
* Built and self-hosted AI infrastructure using Docker, ensuring privacy, cost control, and performance.
* Trained engineers and leaders to build real-world GenAI systems, not demos.

**Recent work (Oct – Nov 2026)**

* **AI Video Studio:** built an automated pipeline that writes, voices, renders, quality-checks, and publishes HERE AND NOW AI's educational YouTube content. It covers code-generated 2D/3D scenes, synced code-typing visuals, subtitles, loudness mastering to −14 LUFS, and YouTube API publishing. Custom Claude Code skills run it from idea to publish, and a hook blocks any video that fails an automated layout check. **16 videos and Shorts published in its first four days**, including a 10-episode *Spring AI for Java Developers* series (RAG with pgvector, tool calling, MCP, agents, LangChain4j).
* **Carevia, unified hospital suite (research prototype):** a single-database hospital platform combining five modules: patient portal, appointments & billing, CRM, HR & payroll, and pharmacy inventory. It was built to study how modules affect each other once they share data; for example, approved leave blocks doctor slots, and prescriptions flow from front desk to pharmacy bill. 94 API routes, 40 tables, rule-level tests; deployed behind Cloudflare Access with a tunnelled Ubuntu backend.
* **AVN Arogya Ayurvedic Hospital:** built a **live voice interpreter** for patient–therapist conversations on a shared tablet. It covers 9 languages on Gemini Live, uses server-minted single-use tokens, and stores nothing; it is deployed on Cloudflare Workers. Also built **Arogya Dining**, an in-patient meal-ordering app in English, Tamil, and Hindi with diet-plan filtering, kitchen production sheets, and delivery rounds.
* **Ledgerly, AI Invoice Intake Assistant (open source, MIT):** extracts and validates invoice fields across 10 file formats and ~40 currencies, with OCR, arithmetic/PO/duplicate checks, and an audit trail. Excel entries are written only after a person confirms. The model is switchable between a local model (Ollama), OpenRouter, and a no-AI mode. 100 backend + 4 end-to-end tests; 72/72 fields correct on the synthetic evaluation set. Built spec-first with GitHub Spec Kit.
* **Conversational commerce agent:** an ordering website for a Chennai café with a LangChain.js agent on Gemma 4. It has six cart and checkout tools, a menu-grounded system prompt, explicit customer confirmation before any order, and per-visitor rate limits.
* **Client web delivery:** data-driven campaign landing pages and a lead-capture form for a Chennai/Coimbatore hair studio (sksage.com) on Cloudflare Pages.

### **Head of Artificial Intelligence**

**Tellestia** | 03/2023 – Present

* Leading the integration of advanced AI capabilities into enterprise middleware and API-driven ecosystems, transforming traditional integration layers into intelligent, context-aware systems.
* Designed **Retrieval-Augmented Generation architectures** that unify data across multiple enterprise systems for real-time insights and decision-making, eliminating data silos.
* Built and orchestrated **multi-agent AI systems** using LangGraph to enable autonomous workflow execution, intelligent API orchestration, and distributed decision-making.
* Led development of **MCP servers and clients** to standardize interactions between LLMs and enterprise systems.
* Fine-tuned and developed domain-specific LLMs optimized for enterprise use cases, focusing on performance, scalability, and accuracy.

**Recent work (Oct – Nov 2026)**

* **Bajaj Life: 16-agent Pre-Sales Platform programme.** Solution architect and technical lead for Tellestia's 16 AI agents on Bajaj Life's Pre-Sales Platform.
  * **Architecture:** on-prem OpenShift, LangGraph agents, MCP tools over Bajaj APIs, a model gateway (Azure OpenAI + open-weight models), PGVector, and human-in-the-loop approval for state changes. Defined a common, versioned agent request/response contract shared by all 16 agents.
  * **First agent built: A02 Lead Scoring & Prioritisation.** A FastAPI service with calibrated gradient-boosting scoring that produces Hot/Warm/Cold bands, a "work today" list with SLA-overdue logic, and plain-language reasons. It comes with a bank-style model validation pack (KS, deciles, gains, PSI/CSI, model card) and an OpenAPI 3 spec, and was walked through with Bajaj and the platform vendor.
  * **Pre-sales and delivery documents:** infrastructure prerequisites (84-row register by agent), a field-level data attribute catalogue (289 fields across 10 domains) with gap analysis, the integration architecture note, a lead-nudge design, and the development methodology. Also presented the security & infrastructure deck to the client CISO, and ran a 6-hour live integration workshop. All documents are generated as code (python-docx, openpyxl, pptxgenjs) so they stay reproducible.
* **Bajaj General Insurance: AI-first app modernisation.** Reverse-engineered the client's shipped customer app (581 activities, 59+ product modules) and answered a 13-point customer-feedback report with a working redesign, presented live to the client.
  * **AI features:** an AI assistant whose answers cite policy clauses, using schema-validated outputs and route-allow-listed actions. A **real-time multilingual voice agent** (English, Tamil, Kannada, Malayalam, Hinglish) with 13 tools and on-screen approval for any action that changes data. **Vision AI** for claim documents, health bills, and four-photo motor-damage estimates.
  * **Engagement and servicing:** gamified wellness, a Care hub with SOS, camera-based heart-rate scan, crash detection, OTP and fingerprint sign-in, Senior mode, family view, and Hindi UI.
  * **Build:** 136 API endpoints on Cloudflare Workers, D1, and R2 (Mumbai-pinned), with 22 end-to-end test suites; AI reply time cut from 8.6 s to 2.5 s.
* **R-Voice: Tellestia's proprietary finance-domain voice model.** Led development of R-Voice, a proprietary Indian-language text-to-speech model built and owned by Tellestia for BFSI customer-service calls. It reads rupee amounts, lakhs, percentages, dates, account numbers, OTPs, and finance terms (EMI, KYC, CIBIL, UPI) correctly in English and Hindi.
  * **Pipeline:** synthetic data generation, ASR-verified training audio, LoRA fine-tuning, and a held-out evaluation harness, plus a deterministic Indian-numbering text normaliser and a WebSocket streaming server.
  * **Results:** on unseen finance sentences, English amounts were spoken correctly in **41 of 42** cases (base model: 0 of 42). Character error rate fell from 0.28 to **0.005**.
* **Bajaj Life: Any Time Mentoring (ATM).** Rebuilt a client "Smart Pitch" prototype into a **fully self-hosted voice-to-voice sales-mentoring app** that uses no hosted or metered AI. The pipeline chains Silero VAD, Smart Turn v3, Whisper (with an Indic Tamil ASR model), Qwen 3.6 MoE via Ollama, and Maya 2 Indian TTS on MLX. It provides AI customer role-play with scoring, product recommendations, and coaching in 10 languages, with ~0.2 s first audio for read-aloud and ~2–3 s for a conversational reply.
* **Tellestia Voice Sales Coach.** A real-time voice coach for life-insurance agents: single-WebSocket streaming ASR → tool-calling LLM → TTS with barge-in, in 12 languages.
  * **Capabilities:** 8 LLM tools (product lookup, term/ULIP/income illustrations from deterministic calculators, objection playbook, role-play scoring), coach, role-play, and quiz modes, and 5 customer personas.
  * **Engineering:** wrote an MLX port of the TTS frame loop and fixed a long-audio decoder crash. Secured access with access codes, session caps, and a Cloudflare Tunnel watchdog.
* **Orion: AI observability platform (production, orioninox.com).** Shipped **Customer Journeys**, a privacy-by-design product-analytics module requested by a banking client. It has a JavaScript SDK and event collector for sessions, paths, clicks, and funnels, with PII masking, hashed IDs, 90-day TTL retention, rate limiting, and an admin erase-customer action, and Orion now uses it on its own site. Also switched on the voice Copilot, added osquery/Grafana Alloy agent onboarding and quota-paced RAG re-indexing, and introduced Claude Code lint/test-gated hooks. The suite grew to **464 backend + 148 browser tests**.

### **Corporate AI Trainer**

**HERE AND NOW AI** | Ongoing

* **PwC (D&A) via upGrad: Claude Code Capability Program.** Delivering a multi-week enterprise programme to **500+ practitioners** in batches of 25–30, across Engineering and Architect tracks. Topics include knowledge repositories, agent chains, multi-agent orchestration, and production readiness, ending in capstone presentations.
* **Agentic AI with Python: global medical-device manufacturer (US & India teams).** A 48-hour, 32-session programme (Nov – Dec 2026) for CNC programmers and maintenance technicians.
  * **Original curriculum:** ReAct, LangGraph with human approval, memory, LlamaIndex & corrective RAG, CrewAI, MCP & A2A, evaluation, observability, red-teaming, and guardrails.
  * **Mid-programme redesign:** when the client's feedback showed the course didn't fit the audience, re-designed it into **"One Agent a Day"**, where learners build a working action-taking agent in every 1-hour class with GitHub Copilot Agent mode. Examples are an invoice-desk agent (12/12 verified runs) and a machine-down SOP responder.
* **Great Learning: GitHub Copilot Expert Track** (10-day programme, squad-based delivery).
* **Open-source teaching material:** [Claude Code Hooks for Beginners](https://github.com/hereandnowai/claude-code-hooks-for-beginners), a 3-hour self-paced lab with 9 hooks, a detective game, and 5 build-your-own challenges, written for non-coders.

### **Data & Cognitive Scientist (HI & AI)**

**HERE AND NOW - The Language Institute**, Chennai | 06/2011 – 06/2018

* Pioneered AI integrations in French language education, creating adaptive learning models using predictive analytics and NLP, a 30% increase in course retention.
* Designed AI-powered platforms for dynamic French language content creation, improving engagement rates by 50%.
* Applied data analytics and statistical modeling to optimize French language curricula.
* Automated administrative functions and developed AI-powered performance-tracking tools, contributing to a 25% increase in student success rates.

---

## **CLIENTS**

**BFSI**
Canara Bank · Bajaj Life · Bajaj General Insurance · NPCI (National Payments Corporation of India)

**Corporate**
Agilysys · Amazon · Metriqe · OPG · PDMR Group · PwC · Radial · SGRI · Tekplay

**Healthcare**
AVN Arogya Ayurvedic Hospital

**Institutions & Training Partners**
DGVC · Dr. MGR University · Great Learning · Sairam · Sathyabama · SSN College · upGrad · Vels University

---

## **KEY PROJECTS & INNOVATIONS**

All actively deployed at scale on Cloudflare Pages/Workers under the [ruthranraghavan.com](https://ruthranraghavan.com) domain network. Selected highlights:

* **Bajaj Life Pre-Sales Platform agents:** 16-agent LangGraph/MCP programme; A02 Lead Scoring agent with bank-style model validation
* **Bajaj General, reimagined:** AI-first insurance app with a multilingual voice agent, vision claims, and policy-citing assistant
* **R-Voice:** Tellestia's proprietary finance-domain Indian-language TTS model
* **Any Time Mentoring & Voice Sales Coach:** self-hosted, open-weight voice-to-voice sales coaching in 10–12 Indian languages
* **Orion** ([orioninox.com](https://orioninox.com)): AI observability platform with ops Copilot and privacy-by-design Customer Journeys analytics
* **Carevia:** unified hospital suite research prototype (portal, billing, CRM, HR, pharmacy)
* **AVN Arogya Live Interpreter:** real-time patient–therapist voice translation in 9 languages
* **Ledgerly AI Invoice Intake Assistant** ([GitHub](https://github.com/hereandnowai/ai-invoice-intake-assistant)): open-source, human-confirmed invoice extraction
* **HERE AND NOW AI Video Studio:** automated idea-to-publish educational video pipeline driven by Claude Code skills
* **Enterprise RAG Knowledge Assistant** ([rag.ruthranraghavan.com](https://rag.ruthranraghavan.com)): hybrid-retrieval RAG system for secure organizational knowledge discovery
* **PsyPal:** AI-powered mental health support platform
* **BharatAI Nexus:** India payments/NPCI-oriented AI platform
* **InsurAI Pro:** client analytics platform for insurance carriers
* **Remix Aura AI Sales Copilot:** AI-driven sales prediction and copiloting
* **Ramsundar Finance AI Platform:** AI-assisted finance workflow platform
* **Orion-X:** AI automation platform on Cloudflare Pages Functions
* **CertifyFlow:** certification/credentialing workflow automation
* **Bill Service Observability:** cost-of-fetch observability dashboard for API/service billing
* Autonomous enterprise operations using LangGraph agent networks
* MCP-based AI tool orchestration platforms
* Voice-first AI assistants for education and operations
* Self-hosted LLM platforms for privacy-sensitive deployments
* AI Professor (multimodal, conversational, adaptive learning)

See the full, continuously updated project list at [ruthranraghavan.com/case-studies](https://ruthranraghavan.com/case-studies).

---

## **TECHNICAL SKILLS**

**Languages & Frameworks**
Python, JavaScript, TypeScript, Java, PyTorch, TensorFlow, MLX

**AI Coding Tools**
Claude Code (full-stack development, QA/test automation, hooks & skills), GitHub Copilot (Agent mode), GitHub Spec Kit

**LLM & GenAI**
LangChain, LangChain.js, LangGraph, LlamaIndex, CrewAI, Spring AI, LangChain4j, Hugging Face, Ollama, OpenRouter, OpenAI-compatible APIs, Google Gemini / Gemma, Groq

**Voice & Speech**
Whisper, Silero VAD, webrtcvad, Smart Turn, LoRA-fine-tuned TTS, Indian-language TTS (Maya), Gemini Live, Workers AI (Whisper), WebSocket audio streaming (AudioWorklet)

**Machine Learning**
scikit-learn, LightGBM, pandas, NumPy, model calibration & validation (KS, Gini/gains, PSI/CSI)

**Agents, Protocols & Harnesses**
MCP, A2A, Tool Calling, Multi-Agent Orchestration, Loop Engineering, Human-in-the-Loop, OpenClaw, Hermes, Custom Agent Harness (in progress)

**Evaluation, Safety & Observability**
RAGAS, DeepEval, Langfuse, NeMo Guardrails, Guardrails AI, Presidio, Prometheus, Loki, Grafana Alloy

**Enterprise & Low-Code Platforms**
Microsoft PowerApps, Microsoft Foundry (Deployment, Fine-tuning, RAG, Guardrails)

**Infrastructure**
Docker, CI/CD (GitHub Actions), Self-hosted GPUs, Apple Silicon (M4 Max), NVIDIA DGX Spark, Linux, OpenShift, Cloudflare Workers/Pages, D1, R2, Access, Tunnel

**Full Stack**
React, Angular, Next.js, Vite, Java, Node.js, Express, Python, FastAPI, PostgreSQL, SQLite, MongoDB, ChromaDB, pgvector, Playwright

**Cloud (Learning)**
AWS, Azure

---
