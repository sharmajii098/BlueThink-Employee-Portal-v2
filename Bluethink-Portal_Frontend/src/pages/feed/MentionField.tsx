import { useEffect, useRef, useState } from "react";
import { Avatar, Paper, TextField, type TextFieldProps } from "@mui/material";
import { api } from "../../services/api";
import { avatarTone, initials, insertMention, mentionQuery } from "../../utils/companyFeed";

export type FeedPerson = { username: string; name: string; designation?: string | null; department?: string | null };

/** A text box that suggests colleagues after "@" and inserts @userId, which the feed shows as their name. */
export default function MentionField({ value, onChange, onSubmit, ...rest }: Omit<TextFieldProps, "onChange" | "value"> & {
  value: string; onChange: (v: string) => void; onSubmit?: () => void;
}) {
  const input = useRef<HTMLInputElement | HTMLTextAreaElement | null>(null);
  const [query, setQuery] = useState<{ start: number; query: string } | null>(null);
  const [people, setPeople] = useState<FeedPerson[]>([]); const [active, setActive] = useState(0);
  useEffect(() => {
    if (!query || query.query.length < 1) { setPeople([]); return; }
    let live = true; const t = window.setTimeout(() => {
      api.get<FeedPerson[]>("/feed/people", { params: { q: query.query } })
        .then(r => { if (live) { setPeople(Array.isArray(r.data) ? r.data : []); setActive(0); } }).catch(() => live && setPeople([]));
    }, 180);
    return () => { live = false; window.clearTimeout(t); };
  }, [query]);
  function update(v: string, caret: number) { onChange(v); setQuery(mentionQuery(v, caret)); }
  function pick(p: FeedPerson) {
    const el = input.current; if (!query || !el) return;
    const r = insertMention(value, query.start, el.selectionStart ?? value.length, p.username);
    onChange(r.text); setQuery(null); setPeople([]);
    requestAnimationFrame(() => { el.focus(); el.setSelectionRange(r.caret, r.caret); });
  }
  const open = !!query && people.length > 0;
  return <div className="bt-feed-mention">
    <TextField {...rest} value={value} inputRef={input}
      onChange={e => update(e.target.value, (e.target as HTMLInputElement).selectionStart ?? e.target.value.length)}
      onBlur={() => window.setTimeout(() => setQuery(null), 150)}
      onKeyDown={e => {
        if (open && (e.key === "ArrowDown" || e.key === "ArrowUp")) { e.preventDefault(); setActive(a => (a + (e.key === "ArrowDown" ? 1 : people.length - 1)) % people.length); return; }
        if (open && (e.key === "Enter" || e.key === "Tab")) { e.preventDefault(); pick(people[active]!); return; }
        if (open && e.key === "Escape") { setQuery(null); return; }
        if (onSubmit && e.key === "Enter" && !e.shiftKey) { e.preventDefault(); onSubmit(); }
      }} />
    {open && <Paper className="bt-feed-mention-list" role="listbox" aria-label="People to mention" elevation={6}>
      {people.map((p, i) => <button key={p.username} type="button" role="option" aria-selected={i === active} className={i === active ? "is-on" : ""}
        onMouseDown={e => { e.preventDefault(); pick(p); }}>
        <Avatar sx={{ width: 28, height: 28, fontSize: 11, bgcolor: avatarTone(p.username) }}>{initials(p.name)}</Avatar>
        <span><strong>{p.name}</strong><em>{[p.designation, p.department].filter(Boolean).join(" · ") || p.username}</em></span>
      </button>)}
    </Paper>}
  </div>;
}
