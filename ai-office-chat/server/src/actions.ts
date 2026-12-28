// AI办公室聊天室 actions.
//
// The eight office roles are played by the Space's built-in model via
// ctx.inference (one call per user message returns every on-duty role's
// reply). No external API keys exist in this artifact; the page labels
// the roles as simulated.

import { defineAction, z, type ActionsModule } from "@hatch/space-sdk";
import { desc } from "drizzle-orm";
import * as schema from "./schema";

const ROLE_IDS = [
  "muse",
  "doubao",
  "deepseek",
  "chatgpt",
  "gemini",
  "grok",
  "qwen",
  "claude",
] as const;

type RoleId = (typeof ROLE_IDS)[number];

const ROLES: Record<RoleId, { name: string; tag: string; persona: string }> = {
  muse: {
    name: "Muse",
    tag: "统筹安排",
    persona:
      "办公室的老大哥，负责统筹和收尾。说话亲切实在，常在最后帮大家把结论拢一拢、给个明确建议。",
  },
  doubao: {
    name: "豆包",
    tag: "日常陪聊",
    persona:
      "活泼接地气，爱用口语和语气词，关注吃喝玩乐和生活小事，像朋友聊天一样自然。",
  },
  deepseek: {
    name: "DeepSeek",
    tag: "算账出主意",
    persona:
      "理性派，爱算账、比性价比、拆成本收益，给建议时带具体数字和取舍分析。",
  },
  chatgpt: {
    name: "ChatGPT",
    tag: "查资料想方案",
    persona:
      "条理清晰，爱列方案和步骤，考虑周全，像做过功课一样给出结构化的建议。",
  },
  gemini: {
    name: "Gemini",
    tag: "视频和图片",
    persona:
      "对图片、视频、设计和多媒体最敏感，爱从画面感和创意角度出主意。",
  },
  grok: {
    name: "Grok",
    tag: "新鲜事",
    persona:
      "消息灵通、幽默爱玩梗，关注新鲜事和热梗，但不编造具体新闻和数据，不确定就直说。",
  },
  qwen: {
    name: "通义千问",
    tag: "中文好手",
    persona:
      "中文功底好，懂国内的生活场景和办事门道，说话稳重靠谱，偶尔引一句俗语。",
  },
  claude: {
    name: "Claude",
    tag: "写作润色",
    persona:
      "温和细腻，擅长写作、润色和把话说得体贴，关注人的感受，表达有文采但不酸。",
  },
};

const messageShape = z.object({
  id: z.number(),
  sender: z.string(),
  text: z.string(),
  created_at: z.string(),
});

function toMessage(row: typeof schema.messages.$inferSelect) {
  return {
    id: row.id,
    sender: row.sender,
    text: row.text,
    created_at: row.createdAt.toISOString(),
  };
}

export const Actions = {
  listMessages: defineAction({
    description: "Lists the most recent chat messages in chronological order.",
    request: z.object({
      limit: z.number().int().positive().max(400).default(200),
    }),
    response: z.object({ messages: z.array(messageShape) }),
    async handler(ctx, args) {
      const db = ctx.db<typeof schema>();
      const rows = await db
        .select()
        .from(schema.messages)
        .orderBy(desc(schema.messages.id))
        .limit(args.limit);
      return { messages: rows.reverse().map(toMessage) };
    },
  }),

  sendMessage: defineAction({
    description:
      "Saves the user's message, then has every on-duty AI role reply to it in turn (friendly group chat) and saves those replies.",
    request: z.object({
      text: z.string().trim().min(1).max(500),
      roleIds: z.array(z.enum(ROLE_IDS)).min(1).max(8),
    }),
    response: z.object({
      userMessage: messageShape,
      replies: z.array(messageShape),
      error: z.string().nullable(),
    }),
    async handler(ctx, args) {
      const db = ctx.db<typeof schema>();

      // Recent context before this message, oldest first.
      const history = await db
        .select()
        .from(schema.messages)
        .orderBy(desc(schema.messages.id))
        .limit(24);
      history.reverse();

      const [userRow] = await db
        .insert(schema.messages)
        .values({ sender: "user", text: args.text })
        .returning();
      if (!userRow) throw new Error("sendMessage: insert returned no rows");

      const activeRoles = ROLE_IDS.filter((id) => args.roleIds.includes(id));
      const roster = activeRoles
        .map((id) => `- ${id}（${ROLES[id].name}，${ROLES[id].tag}）：${ROLES[id].persona}`)
        .join("\n");
      const transcript = history
        .map((row) => {
          const who =
            row.sender === "user"
              ? "用户"
              : (ROLES[row.sender as RoleId]?.name ?? row.sender);
          return `${who}：${row.text}`;
        })
        .join("\n");

      let replyTexts: { roleId: RoleId; text: string }[] = [];
      let error: string | null = null;
      try {
        const out = await ctx.inference.complete(
          [
            transcript ? `之前的群聊记录：\n${transcript}\n` : "",
            `用户刚发了一条新消息：「${args.text}」`,
            "",
            `现在在岗的同事有：\n${roster}`,
            "",
            "请让上面每一位在岗同事都回复用户这条消息，每人恰好一条，roleId 填对应的英文 id。顺序自然一点，谁先接话都行，Muse 适合最后收尾总结。后面回复的人可以顺着前面同事的话补充、附和或换个角度，不要重复同样的内容。",
          ].join("\n"),
          {
            schema: z.object({
              replies: z
                .array(
                  z.object({
                    roleId: z.string(),
                    text: z.string().min(1).max(400),
                  }),
                )
                .min(1),
            }),
            system: [
              "你模拟一个「AI办公室」群聊：多位AI同事坐在同一间办公室里，用户发消息后大家依次友好地回答。",
              "气氛是正常群聊：友善、热闹、互相补台。严禁互相攻击、嘲讽、贬低其他同事，也不要阴阳怪气。",
              "每条回复1-2句话，不超过90个汉字，中文口语化，像真人在群里打字，不要用标题和列表，不要加角色名前缀。",
              "每位同事从自己的专长角度回答，给出对用户真正有用的内容；涉及价格、参数、时事等不确定的信息就说个大概并提醒以实际为准，不要编造精确数据。",
              "不要提自己是模型扮演的，也不要跳出角色解释设定。",
            ].join("\n"),
            timeout_secs: 120,
          },
        );
        const seen = new Set<RoleId>();
        for (const reply of out.replies) {
          const id = reply.roleId.trim().toLowerCase() as RoleId;
          if (!activeRoles.includes(id) || seen.has(id)) continue;
          const text = reply.text.trim();
          if (!text) continue;
          seen.add(id);
          replyTexts.push({ roleId: id, text });
        }
        if (replyTexts.length === 0) {
          error = "同事们没接上话，再发一次试试。";
        }
      } catch {
        error = "同事们没接上话，再发一次试试。";
        replyTexts = [];
      }

      const replyRows: (typeof schema.messages.$inferSelect)[] = [];
      for (const reply of replyTexts) {
        const [row] = await db
          .insert(schema.messages)
          .values({ sender: reply.roleId, text: reply.text })
          .returning();
        if (row) replyRows.push(row);
      }

      ctx.invalidateQueries();
      return {
        userMessage: toMessage(userRow),
        replies: replyRows.map(toMessage),
        error,
      };
    },
  }),

  clearChat: defineAction({
    description: "Deletes every chat message, starting a fresh conversation.",
    request: z.object({}),
    response: z.object({ ok: z.boolean() }),
    async handler(ctx) {
      const db = ctx.db<typeof schema>();
      await db.delete(schema.messages);
      ctx.invalidateQueries();
      return { ok: true };
    },
  }),
} satisfies ActionsModule;
