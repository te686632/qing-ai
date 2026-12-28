import { useEffect, useRef, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { actionFields } from "@hatch/space-sdk/fields" with { type: "macro" };
import type { Actions } from "../../server/src/actions";
import { api, type ApiResponse } from "./api";

const FIELDS = actionFields<typeof Actions>();

type Message = ApiResponse<typeof api, "listMessages">["messages"][number];
type RoleId =
  | "muse"
  | "doubao"
  | "deepseek"
  | "chatgpt"
  | "gemini"
  | "grok"
  | "qwen"
  | "claude";

interface Role {
  id: RoleId;
  name: string;
  tag: string;
  color: string;
  bar: [string, string, string];
}

const ROLES: Role[] = [
  { id: "muse", name: "Muse", tag: "统筹安排", color: "#e08a2e", bar: ["#e08a2e", "#f2b544", "#58b368"] },
  { id: "doubao", name: "豆包", tag: "日常陪聊", color: "#f0654f", bar: ["#f0654f", "#f2b544", "#2aa7c9"] },
  { id: "deepseek", name: "DeepSeek", tag: "算账出主意", color: "#2f6fed", bar: ["#2f6fed", "#58b368", "#f2b544"] },
  { id: "chatgpt", name: "ChatGPT", tag: "查资料想方案", color: "#1fa37a", bar: ["#1fa37a", "#2f6fed", "#f2b544"] },
  { id: "gemini", name: "Gemini", tag: "视频和图片", color: "#7c5cd6", bar: ["#7c5cd6", "#e563b8", "#2aa7c9"] },
  { id: "grok", name: "Grok", tag: "新鲜事", color: "#44484f", bar: ["#44484f", "#f0654f", "#f2b544"] },
  { id: "qwen", name: "通义千问", tag: "中文好手", color: "#2aa7c9", bar: ["#2aa7c9", "#7c5cd6", "#58b368"] },
  { id: "claude", name: "Claude", tag: "写作润色", color: "#d96f4e", bar: ["#d96f4e", "#e08a2e", "#7c5cd6"] },
];

const ROLE_BY_ID = new Map(ROLES.map((r) => [r.id, r]));

const SAMPLE_QUESTIONS = [
  "2核2GB的服务器能用来干啥？",
  "今晚吃啥好？",
  "帮我想个周末计划",
  "专科毕业找啥工作好？",
];

function RoleIcon({ id, cutout }: { id: RoleId; cutout: string }) {
  switch (id) {
    case "muse":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <ellipse cx="12" cy="15.6" rx="4.6" ry="3.9" />
          <circle cx="5.2" cy="11" r="2" />
          <circle cx="8.6" cy="7.6" r="2.15" />
          <circle cx="13" cy="6.8" r="2.15" />
          <circle cx="17.2" cy="8.6" r="2" />
        </svg>
      );
    case "doubao":
      return (
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" aria-hidden="true">
          <circle cx="8.4" cy="9.6" r="0.4" fill="currentColor" />
          <circle cx="15.6" cy="9.6" r="0.4" fill="currentColor" />
          <path d="M6.5 13.5c1.6 2.4 3.5 3.6 5.5 3.6s3.9-1.2 5.5-3.6" />
          <path d="M12 3.4c.9 1.1 2.3 1.5 3.6 1.1-.3 1.3-1.3 2.3-2.6 2.6" />
        </svg>
      );
    case "deepseek":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <path d="M2.2 12c3-4.6 7.1-7.1 11.2-7.1 4.4 0 7.9 2.9 8.9 7.1-1 4.2-4.5 7.1-8.9 7.1-4.1 0-8.2-2.5-11.2-7.1z" />
          <circle cx="17" cy="10" r="1.35" fill={cutout} />
        </svg>
      );
    case "chatgpt":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          {[0, 60, 120, 180, 240, 300].map((deg) => (
            <ellipse
              key={deg}
              cx="12"
              cy="6.6"
              rx="2.7"
              ry="4.1"
              transform={`rotate(${deg} 12 12)`}
            />
          ))}
          <circle cx="12" cy="12" r="2.1" fill={cutout} />
        </svg>
      );
    case "gemini":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <path d="M11 2.5c.7 5.2 2.3 6.8 7.5 7.5-5.2.7-6.8 2.3-7.5 7.5-.7-5.2-2.3-6.8-7.5-7.5 5.2-.7 6.8-2.3 7.5-7.5z" />
          <path d="M18.6 14.6c.3 2.2 1 2.9 3.2 3.2-2.2.3-2.9 1-3.2 3.2-.3-2.2-1-2.9-3.2-3.2 2.2-.3 2.9-1 3.2-3.2z" />
        </svg>
      );
    case "grok":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <path d="M13.2 2 4.4 13.6h6.4L9.4 22l8.8-11.6h-6.4L13.2 2z" />
        </svg>
      );
    case "qwen":
      return (
        <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <path d="M7 18.5a4.5 4.5 0 0 1-.6-8.96A6 6 0 0 1 18 8.2a4.8 4.8 0 0 1-.8 9.5c-.4.5-1 .8-1.7.8H7z" />
        </svg>
      );
    case "claude":
      return (
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.3" strokeLinecap="round" aria-hidden="true">
          <circle cx="12" cy="12" r="3.6" fill="currentColor" stroke="none" />
          <path d="M12 2.8v2.6M12 18.6v2.6M2.8 12h2.6M18.6 12h2.6M5.5 5.5l1.8 1.8M16.7 16.7l1.8 1.8M18.5 5.5l-1.8 1.8M7.3 16.7l-1.8 1.8" />
        </svg>
      );
  }
}

function formatTime(iso: string): string {
  const d = new Date(iso);
  const hh = String(d.getHours()).padStart(2, "0");
  const mm = String(d.getMinutes()).padStart(2, "0");
  return `${hh}:${mm}`;
}

type Phase = "idle" | "thinking" | "revealing";

export function App() {
  const queryClient = useQueryClient();
  const messagesQuery = useQuery({
    queryKey: ["messages"],
    queryFn: () => api.listMessages({ limit: 200 }),
  });

  const [draft, setDraft] = useState("");
  const [activeIds, setActiveIds] = useState<RoleId[]>(ROLES.map((r) => r.id));
  const [phase, setPhase] = useState<Phase>("idle");
  const [pendingUser, setPendingUser] = useState<Message | null>(null);
  const [batch, setBatch] = useState<Message[]>([]);
  const [revealed, setRevealed] = useState(0);
  const [error, setError] = useState("");
  const [confirmClear, setConfirmClear] = useState(false);
  const scrollRef = useRef<HTMLDivElement>(null);

  const serverMessages = messagesQuery.data?.messages ?? [];

  // Merge server history with the in-flight batch, deduped by id, so the
  // sequential reveal never double-renders after a refetch.
  const serverIds = new Set(serverMessages.map((m) => m.id));
  const merged: Message[] = [...serverMessages];
  if (pendingUser && !serverIds.has(pendingUser.id)) merged.push(pendingUser);
  for (const reply of batch.slice(0, revealed)) {
    if (!serverIds.has(reply.id)) merged.push(reply);
  }

  const nextRole =
    phase === "revealing" && revealed < batch.length
      ? ROLE_BY_ID.get(batch[revealed]?.sender as RoleId)
      : undefined;

  const send = useMutation({
    mutationFn: (text: string) => api.sendMessage({ text, roleIds: activeIds }),
    onSuccess: (result) => {
      setPendingUser(result.userMessage);
      if (result.error || result.replies.length === 0) {
        setError(result.error ?? "同事们没接上话，再发一次试试。");
        setBatch([]);
        setRevealed(0);
        setPhase("idle");
        void queryClient.invalidateQueries({ queryKey: ["messages"] });
        return;
      }
      setBatch(result.replies);
      setRevealed(0);
      setPhase("revealing");
    },
    onError: () => {
      setError("没发出去，检查一下网络再试一次。");
      setPendingUser(null);
      setPhase("idle");
      void queryClient.invalidateQueries({ queryKey: ["messages"] });
    },
  });

  const clear = useMutation({
    mutationFn: () => api.clearChat({}),
    onSuccess: () => {
      setConfirmClear(false);
      setPendingUser(null);
      setBatch([]);
      setRevealed(0);
      setPhase("idle");
      setError("");
      void queryClient.invalidateQueries({ queryKey: ["messages"] });
    },
    onError: () => setError("清空失败，再试一次。"),
  });

  // Reveal replies one by one, like colleagues typing in turn.
  useEffect(() => {
    if (phase !== "revealing") return;
    if (revealed < batch.length) {
      const t = setTimeout(() => setRevealed((n) => n + 1), 850);
      return () => clearTimeout(t);
    }
    const t = setTimeout(() => {
      setPhase("idle");
      setPendingUser(null);
      setBatch([]);
      setRevealed(0);
      void queryClient.invalidateQueries({ queryKey: ["messages"] });
    }, 450);
    return () => clearTimeout(t);
  }, [phase, revealed, batch, queryClient]);

  // Keep the newest message in view.
  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTo({ top: el.scrollHeight, behavior: "smooth" });
  }, [merged.length, phase, revealed]);

  function submitText(raw: string) {
    const text = raw.trim();
    if (!text) {
      setError("先写点什么再发。");
      return;
    }
    if (phase !== "idle") return;
    setError("");
    setDraft("");
    setPendingUser({
      id: -1,
      sender: "user",
      text,
      created_at: new Date().toISOString(),
    });
    setBatch([]);
    setRevealed(0);
    setPhase("thinking");
    send.mutate(text);
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    submitText(draft);
  }

  function toggleRole(id: RoleId) {
    setActiveIds((prev) => {
      if (prev.includes(id)) {
        if (prev.length === 1) {
          setError("至少留一位同事在岗，不然没人回你了。");
          return prev;
        }
        return prev.filter((x) => x !== id);
      }
      setError("");
      return ROLES.map((r) => r.id).filter((x) => x === id || prev.includes(x));
    });
  }

  const busy = phase !== "idle";

  return (
    <div className="app">
      <header className="topbar">
        <div>
          <h1>AI 办公室</h1>
          <div className="subtitle">
            AI 聊天室 · {activeIds.length} 位同事在岗
          </div>
        </div>
        <button
          type="button"
          className={confirmClear ? "new-chat-btn confirm" : "new-chat-btn"}
          aria-label={confirmClear ? "确定清空全部聊天" : "新对话"}
          onClick={() => {
            if (confirmClear) clear.mutate();
            else setConfirmClear(true);
          }}
          onBlur={() => setConfirmClear(false)}
        >
          {confirmClear ? "确定清空？" : "新对话"}
        </button>
      </header>

      <div className="body">
        <aside className="roster" aria-label="办公室同事">
          <div className="roster-title">办公室同事</div>
          <div className="roster-list">
            {ROLES.map((role) => {
              const on = activeIds.includes(role.id);
              return (
                <button
                  key={role.id}
                  type="button"
                  className={on ? "desk" : "desk off"}
                  aria-label={`${role.name}，${role.tag}，${on ? "在岗，点一下让他休息" : "休息中，点一下叫他回来"}`}
                  aria-pressed={on}
                  onClick={() => toggleRole(role.id)}
                >
                  <span className="avatar" style={{ background: role.color }}>
                    <RoleIcon id={role.id} cutout={role.color} />
                  </span>
                  <span className="desk-info">
                    <span className="desk-name">{role.name}</span>
                    <span className="desk-tag">{role.tag}</span>
                    <span className="status-bar" aria-hidden="true">
                      {role.bar.map((c, i) => (
                        <i key={i} style={{ background: c }} />
                      ))}
                    </span>
                  </span>
                  <span className="status-text">{on ? "在岗" : "休息"}</span>
                </button>
              );
            })}
          </div>
          <p className="roster-note">
            角色由 Space 自带模型扮演，不是各家官方模型。点头像可让同事休息或回来。
          </p>
        </aside>

        <div className="chat-col">
          <div className="messages" ref={scrollRef}>
            {messagesQuery.isPending && (
              <div className="load-state">正在打开办公室的门…</div>
            )}
            {messagesQuery.isError && (
              <div className="load-state">
                聊天记录没加载出来，
                <button
                  type="button"
                  className="chip"
                  onClick={() => void messagesQuery.refetch()}
                >
                  点这里重试
                </button>
              </div>
            )}
            {!messagesQuery.isPending &&
              merged.length === 0 &&
              phase === "idle" && (
                <div className="welcome">
                  <h2>同事们都在，问点啥？</h2>
                  <p>
                    发一条消息，在岗的 AI
                    同事会一个接一个友好地回答你，各说各的专长。
                  </p>
                  <div className="chips">
                    {SAMPLE_QUESTIONS.map((q) => (
                      <button
                        key={q}
                        type="button"
                        className="chip"
                        onClick={() => submitText(q)}
                      >
                        {q}
                      </button>
                    ))}
                  </div>
                </div>
              )}

            {merged.map((msg) => {
              if (msg.sender === "user") {
                return (
                  <div key={msg.id} className="msg-row user">
                    <div className="msg-avatar" aria-hidden="true">
                      你
                    </div>
                    <div className="msg-main">
                      <div className="msg-head">
                        <span className="msg-name">你</span>
                        <span className="msg-time">
                          {formatTime(msg.created_at)}
                        </span>
                      </div>
                      <div className="bubble">{msg.text}</div>
                    </div>
                  </div>
                );
              }
              const role = ROLE_BY_ID.get(msg.sender as RoleId);
              if (!role) return null;
              return (
                <div key={msg.id} className="msg-row">
                  <div
                    className="msg-avatar"
                    style={{ background: role.color }}
                    aria-hidden="true"
                  >
                    <RoleIcon id={role.id} cutout={role.color} />
                  </div>
                  <div className="msg-main">
                    <div className="msg-head">
                      <span className="msg-name" style={{ color: role.color }}>
                        {role.name}
                      </span>
                      <span className="msg-tag">{role.tag}</span>
                      <span className="msg-time">
                        {formatTime(msg.created_at)}
                      </span>
                    </div>
                    <div className="bubble">{msg.text}</div>
                  </div>
                </div>
              );
            })}

            {phase === "thinking" && (
              <div className="typing-row" role="status">
                <span>同事们收到啦，正在想怎么回</span>
                <span className="typing-dots" aria-hidden="true">
                  <i />
                  <i />
                  <i />
                </span>
              </div>
            )}
            {phase === "revealing" && nextRole && (
              <div className="typing-row" role="status">
                <span
                  className="msg-avatar"
                  style={{ background: nextRole.color, width: 30, height: 30 }}
                  aria-hidden="true"
                >
                  <RoleIcon id={nextRole.id} cutout={nextRole.color} />
                </span>
                <span>{nextRole.name} 正在输入</span>
                <span className="typing-dots" aria-hidden="true">
                  <i />
                  <i />
                  <i />
                </span>
              </div>
            )}
          </div>

          <div className="composer-wrap">
            {error && (
              <p className="error-line" role="alert">
                {error}
              </p>
            )}
            <form className="composer" onSubmit={onSubmit}>
              <textarea
                {...FIELDS.sendMessage.text}
                aria-label="发消息给 AI 同事们"
                placeholder="问他们…都会回答"
                rows={1}
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault();
                    submitText(draft);
                  }
                }}
              />
              <button
                type="submit"
                className="send-btn"
                aria-label="发送"
                disabled={busy || !draft.trim()}
              >
                <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                  <path d="M12 19V6.8M6.2 11.6 12 5.8l5.8 5.8" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </button>
            </form>
          </div>
        </div>
      </div>
    </div>
  );
}
