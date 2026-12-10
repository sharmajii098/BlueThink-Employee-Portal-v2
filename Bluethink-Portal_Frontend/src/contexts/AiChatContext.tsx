import { newDraft, updateDraft, draftPrompt, type ActionDraft } from "../utils/aiDraftConversation";
import { suggestDraftFields } from "../utils/aiActionHints";
import { actionIntent, actionLabel, actionPermissionMessage } from "../utils/aiActionIntent";
import { resolveFollowUp, completedIntent, reportDownload, type ChatIntent } from "../utils/aiConversation";
import { downloadAiAttendance } from "../utils/aiAttendanceExport";
import { createContext, useContext, useEffect, useRef, useState, type Dispatch, type ReactNode, type SetStateAction } from "react";
import { useSelector } from "react-redux";
import type { RootState } from "../store";
import { api } from "../services/api";
import { AiChatCooldown } from "../utils/aiRetryAfter";
import { safeAiChatError } from "../utils/aiSafeError";

export type AiMessage = { id: string; role: "user" | "assistant"; text: string };
type AiChatState = {
  messages: AiMessage[];
  actionDraft: ActionDraft | null;
  clearActionDraft: () => void;
  setMessages: Dispatch<SetStateAction<AiMessage[]>>;
  prompt: string;
  setPrompt: Dispatch<SetStateAction<string>>;
  busy: boolean;
  elapsedSeconds: number;
  cooldownSeconds: number;
  error: string;
  setError: Dispatch<SetStateAction<string>>;
  sendMessage: (value?: string) => Promise<void>;
  resetChat: () => void;
  cancelMessage: () => void;
};
const AiChatContext = createContext<AiChatState | null>(null);

function getAiAnswer(data: unknown): string | null {
  if (typeof data === "string") return data.trim() ? data : null;
  if (!data || typeof data !== "object") return null;

  for (const key of ["answer", "response", "message", "content"]) {
    const value = (data as Record<string, unknown>)[key];
    if (typeof value === "string" && value.trim()) return value;
  }
  return null;
}

/** One in-memory conversation for popup/full-page views, scoped to this signed-in session. */
export function AiChatProvider({ children }: { children: ReactNode }) {
  const session = useSelector((state: RootState) => state.auth.session);
  // A changed session must never render the previous session's chat state,
  // even for one render before an effect runs. React remounts the state owner.
  const sessionKey = JSON.stringify([session?.token ?? null, session?.userId ?? null, session?.role ?? null]);
  return <SessionAiChatProvider key={sessionKey}>{children}</SessionAiChatProvider>;
}

function SessionAiChatProvider({ children }: { children: ReactNode }) {
  const session = useSelector((state: RootState) => state.auth.session);
  const [messages, setMessages] = useState<AiMessage[]>([]);
  const [actionDraft, renderActionDraft] = useState<ActionDraft | null>(null);
  const draftRef = useRef<ActionDraft | null>(null);
  function setActionDraft(value: ActionDraft | null) {
    draftRef.current = value;
    renderActionDraft(value);
  }
  const [prompt, setPrompt] = useState("");
  const [busy, setBusy] = useState(false);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);

  useEffect(() => {
    setElapsedSeconds(0);
    if (!busy) return;

    const started = Date.now();

    const timer = window.setInterval(() => {
      setElapsedSeconds(Math.floor((Date.now() - started) / 1000));
    }, 1000);

    return () => window.clearInterval(timer);
  }, [busy]);
  const [cooldown] = useState(() => new AiChatCooldown());
  const [cooldownSeconds, setCooldownSeconds] = useState(0);
  const coolingDown = cooldownSeconds > 0;
  const [error, setError] = useState("");
  const pending = useRef(false);
  const active = useRef(true);
  const request = useRef<AbortController | null>(null);
  const sequence = useRef(0);
  const pendingText = useRef("");
  // Store only a local intent marker, never transcript or response data.
  const intentContext = useRef<ChatIntent | null>(null);

  useEffect(() => {
    active.current = true;
    return () => { active.current = false; request.current?.abort(); };
  }, []);

  // Never show a previous signed-in account's in-memory AI conversation to a
  // different user. Abort an old request when identity/session changes.
  useEffect(() => {
    request.current?.abort();
    intentContext.current = null;
    request.current = null;
    pending.current = false; pendingText.current = "";
    setBusy(false);
    setActionDraft(null);
    setMessages([]);
    setPrompt("");
    setError("");
    cooldown.clear();
    setCooldownSeconds(0);
  }, [session?.token, session?.userId, session?.role, cooldown]);

  // A single timer serves both chat views.
  // It only updates display state; it never sends messages.
  useEffect(() => {
    if (!coolingDown) return;

    const update = () => {
      setCooldownSeconds(cooldown.remainingSeconds());
    };

    const timer = window.setInterval(update, 250);

    window.addEventListener("focus", update);
    document.addEventListener("visibilitychange", update);

    return () => {
      window.clearInterval(timer);
      window.removeEventListener("focus", update);
      document.removeEventListener("visibilitychange", update);
    };
  }, [cooldown, coolingDown]);

  async function sendMessage(value = prompt) {
    const text = value.trim();
    if (!text || pending.current) return;

    // Recheck the actual deadline, not potentially
    // stale rendered countdown state.
    const remaining = cooldown.remainingSeconds();

    if (remaining > 0) {
      setCooldownSeconds(remaining);
      return;
    }

    setCooldownSeconds(0);
    if (text.length > 2000) { setError("Use no more than 2,000 characters."); return; }
    if (!session?.token) {
      setError(safeAiChatError(401));
      return;
    }
    const previous = intentContext.current;
    const query = resolveFollowUp(text, previous);
    const exportRequest = reportDownload(text, previous);
    intentContext.current = null;
    pending.current = true; pendingText.current = text;
    const controller = new AbortController();
    request.current = controller;
    const id = `${Date.now()}-${++sequence.current}`;
    setPrompt(""); setError(""); setBusy(true);
    setMessages(current => [...current, { id: `${id}-u`, role: "user", text }]);
    try {

      if (/^cancel draft[.!]?$/i.test(text)) {
        setActionDraft(null);
        setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: "Chat draft cleared. No request has been submitted by this operation."}]);
        return;
      }
      if (draftRef.current) {
        const updated = updateDraft(draftRef.current, text);
        if (updated) {
          setActionDraft(updated.draft);
          setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: updated.reply}]);
          return;
        }
      }
      if (/^(?:(?:duration|start date|end date|leave type|leave category|reason|work date|hours worked|work mode|expense category|amount in INR|expense date|HR category|ticket category|overtime hours|compensation|work summary|subject|details|issue|purpose|priority|project|receipt reference)\s*:|(?:FULL_DAY|FIRST_HALF|SECOND_HALF|OFFICE|WFH|HYBRID|work from home|work from office|working from office|working from home|hybrid working)[.!?]?$)/i.test(text)) {
        setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: draftRef.current ? "That field could not be applied to your current draft. " + draftPrompt(draftRef.current) : "There is no active chat draft. If you opened an action form, continue in that form; otherwise start a new request. Nothing has been submitted."}]);
        return;
      }
      const permissionMessage = actionPermissionMessage(text, String(session.role || ""));
      if (permissionMessage) {
        setActionDraft(null);
        setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: permissionMessage}]);
        return;
      }
      const draft = actionIntent(text, String(session.role || ""));
      if (draft) {
        const hints = suggestDraftFields(text, draft);
        const collected = newDraft(draft, hints);
        setActionDraft(collected);
        const guidance = draft.startsWith("REVIEW_") ? "Choose Prepare to select an authorized record and make your own decision. Nothing has been submitted." : draftPrompt(collected);
        setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: `I can help prepare your ${actionLabel[draft]}. ${guidance}`}]);
        return;
      }
      if (exportRequest) {
        await downloadAiAttendance(exportRequest.format, exportRequest.from, exportRequest.to, controller.signal);
        if (active.current && request.current === controller && !controller.signal.aborted) {
          intentContext.current = previous;
          setMessages(current => [...current, {id: `${id}-a`, role: "assistant", text: `Attendance ${exportRequest.format.toUpperCase()} download requested for ${exportRequest.from} to ${exportRequest.to}.`}]);
        }
        return;
      }
      const response = await api.post("/ai/chat", { message: query }, {
        headers: { Authorization: `Bearer ${session.token}` },
        signal: controller.signal,
        timeout: 150000, // Longer than server model read timeout to show its real error.
      });
      if (active.current && request.current === controller && !controller.signal.aborted) {
        const answer = getAiAnswer(response.data);
        if (answer === null) {
          throw Object.assign(
            new Error("Invalid AI response"),
            { code: "AI_INVALID_RESPONSE" }
          );
        }
        intentContext.current = completedIntent(query, answer);
        setMessages(current => [...current, { id: `${id}-a`, role: "assistant", text: answer }]);
      }
    } catch (failure: unknown) {
      if (!active.current || request.current !== controller || controller.signal.aborted) return;
      intentContext.current = previous;
      // A failed read-only chat request should be easy to retry without an orphan user bubble.
      // Do not overwrite a new draft typed while waiting for the response.
      setMessages(current => current.filter(item => item.id !== `${id}-u`));
      setPrompt(current => current.trim() ? current : text);
      const problem = failure as {
        code?: string;
        response?: {
          status?: number;
          headers?: unknown; data?: { code?: unknown };

        };
      };

      const status = problem?.response?.status;

      const waitSeconds = cooldown.begin(
        status,
        problem?.response?.headers
      );

      if (waitSeconds > 0) {
        // The failed user bubble was already removed
        // and the draft restored above.
        setCooldownSeconds(waitSeconds);
        return;
      }
      setError(safeAiChatError(status, problem?.response?.data?.code ?? problem?.code));
    } finally {
      if (active.current && request.current === controller) {
        pending.current = false; pendingText.current = ""; setBusy(false); request.current = null;
      }
    }
  }

  function cancelMessage() {
    const controller = request.current;
    if (!controller || !pending.current) return;
    controller.abort();
    // Explicit cancel is not a failed server request; the user can edit/retry their draft.
    const text = pendingText.current;
    pending.current = false; pendingText.current = ""; request.current = null;
    setBusy(false);
    setMessages(current => current.filter(m => !(m.role === "user" && m.text === text && m.id === current[current.length - 1]?.id)));
    setPrompt(current => current.trim() ? current : text);
    setError("Request cancelled. Your question is preserved in the input.");
  }

  function resetChat() {
    if (pending.current) return;
    intentContext.current = null;
    setActionDraft(null);
    setMessages([]); setPrompt(""); setError("");
  }

  return <AiChatContext.Provider value={{ messages, actionDraft, clearActionDraft: () => setActionDraft(null), setMessages: value => { intentContext.current = null; setActionDraft(null); setMessages(value); }, prompt, setPrompt, busy, elapsedSeconds, cooldownSeconds, error, setError, sendMessage, resetChat, cancelMessage }}>
    {children}
  </AiChatContext.Provider>;
}

export function useAiChat() {
  const value = useContext(AiChatContext);
  if (!value) throw new Error("AI chat must be rendered within AiChatProvider");
  return value;
}
