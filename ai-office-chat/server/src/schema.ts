import { integer, sqliteTable, text } from "drizzle-orm/sqlite-core";

// One row per chat message. sender is "user" or a role id
// (muse / doubao / deepseek / chatgpt / gemini / grok / qwen / claude).
export const messages = sqliteTable("messages", {
  id: integer("id").primaryKey({ autoIncrement: true }),
  sender: text("sender").notNull(),
  text: text("text").notNull(),
  createdAt: integer("created_at", { mode: "timestamp_ms" })
    .notNull()
    .$defaultFn(() => new Date()),
});
