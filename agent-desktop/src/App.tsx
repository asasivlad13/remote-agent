
import { useEffect, useRef, useState } from "react";
import { invoke } from "@tauri-apps/api/core";
import {
    Activity,
    CheckCircle2,
    ChevronRight,
    CircleAlert,
    Info,
    LayoutDashboard,
    LogOut,
    Monitor,
    Settings2,
    Video,
    Wifi,
    WifiOff,
} from "lucide-react";
import AuthScreen from "./AuthScreen";
import "./App.css";

type Page = "home" | "settings" | "about";

type AgentStatus = {
    available: boolean;
    pcName: string | null;
    pcId: number | null;
    websocketConnected: boolean;
    registrationConfirmed: boolean;
    registrationError: string | null;
    videoRequested: boolean;
    videoRunning: boolean;
    processId: number | null;
    updatedAt: string | null;
};

type AutostartStatus = {
    supported: boolean;
    enabled: boolean;
    canEnable: boolean;
};

type RenameResult = {
    success: boolean;
    name: string;
};

const emptyStatus: AgentStatus = {
    available: false,
    pcName: null,
    pcId: null,
    websocketConnected: false,
    registrationConfirmed: false,
    registrationError: null,
    videoRequested: false,
    videoRunning: false,
    processId: null,
    updatedAt: null,
};

const navigation = [
    { id: "home" as Page, title: "Главная", icon: LayoutDashboard },
    { id: "settings" as Page, title: "Настройки", icon: Settings2 },
    { id: "about" as Page, title: "О программе", icon: Info },
];

function Card({
                  children,
                  className = "",
              }: {
    children: React.ReactNode;
    className?: string;
}) {
    return (
        <div
            className={`rounded-2xl border border-slate-200 bg-white p-5 shadow-sm ${className}`}
        >
            {children}
        </div>
    );
}

function Detail({
                    label,
                    value,
                }: {
    label: string;
    value: string;
}) {
    return (
        <div className="flex items-center justify-between gap-3 border-b border-slate-100 py-3 last:border-0">
            <span className="text-sm text-slate-500">{label}</span>
            <span className="text-right text-sm font-semibold text-slate-800">
                {value}
            </span>
        </div>
    );
}

export default function App() {
    const [accountEmail, setAccountEmail] = useState<string | null>(null);
    const [restoring, setRestoring] = useState(true);
    const [restoreError, setRestoreError] = useState("");
    const restoreRequest = useRef<Promise<string | null> | null>(null);
    const [loggingOut, setLoggingOut] = useState(false);
    const [logoutError, setLogoutError] = useState("");
    const [page, setPage] = useState<Page>("home");
    const [status, setStatus] = useState<AgentStatus>(emptyStatus);
    const [loading, setLoading] = useState(true);
    const [readError, setReadError] = useState(false);
    const [computerNameInput, setComputerNameInput] = useState("");
    const [renaming, setRenaming] = useState(false);
    const [renameMessage, setRenameMessage] = useState("");
    const [renameError, setRenameError] = useState(false);
    const [autostartStatus, setAutostartStatus] = useState<AutostartStatus | null>(null);
    const [autostartBusy, setAutostartBusy] = useState(false);
    const [autostartError, setAutostartError] = useState("");

    useEffect(() => {
        let active = true;

        if (!restoreRequest.current) {
            restoreRequest.current = invoke<string | null>("restore_session_command");
        }

        void restoreRequest.current.then((email) => {
            if (active && email) {
                setAccountEmail(email);
            }
        }).catch((error) => {
            if (active) {
                setRestoreError(typeof error === "string"
                    ? error : "Не удалось восстановить авторизацию");
            }
        }).finally(() => {
            if (active) setRestoring(false);
        });

        return () => { active = false; };
    }, []);

    useEffect(() => {
        if (!accountEmail) return;

        let active = true;

        const refresh = async () => {
            try {
                const data = await invoke<AgentStatus>("get_agent_status");

                if (!active) return;

                setStatus(data);
                setReadError(false);
            } catch {
                if (!active) return;

                setStatus(emptyStatus);
                setReadError(true);
            } finally {
                if (active) {
                    setLoading(false);
                }
            }
        };

        void refresh();

        const timer = window.setInterval(() => {
            void refresh();
        }, 3000);

        return () => {
            active = false;
            window.clearInterval(timer);
        };
    }, [accountEmail]);

    useEffect(() => {
        if (!renaming) {
            setComputerNameInput(status.pcName ?? "");
        }
    }, [status.pcName, renaming]);

    const handleLogout = async () => {
        if (loggingOut || renaming || autostartBusy) return;

        setLoggingOut(true);
        setLogoutError("");

        try {
            const warning = await invoke<string | null>("stop_agent_command");

            const currentStatus = await invoke<AgentStatus>("get_agent_status");

            if (currentStatus.available) {
                throw new Error("Не удалось остановить агент");
            }

            setStatus(emptyStatus);
            setPage("home");
            setComputerNameInput("");
            setRenameMessage("");
            setRenameError(false);
            setReadError(false);
            setLoading(true);
            setAutostartStatus(null);
            setAutostartError("");
            setRestoreError(warning ?? "");
            setAccountEmail(null);
        } catch (error) {
            setLogoutError(
                typeof error === "string"
                    ? error
                    : error instanceof Error
                        ? error.message
                        : "Не удалось выйти из аккаунта"
            );
        } finally {
            setLoggingOut(false);
        }
    };


    const running = status.available;
    const connected = running && status.websocketConnected;
    const registered = connected && status.registrationConfirmed;
    const streaming = registered && status.videoRunning;

    useEffect(() => {
        if (!accountEmail || page !== "settings" || autostartBusy || loggingOut) return;

        let active = true;
        void invoke<AutostartStatus>("get_autostart_status").then((data) => {
            if (active) setAutostartStatus(data);
        }).catch((error) => {
            if (active) {
                setAutostartStatus(null);
                setAutostartError(typeof error === "string" ? error : "Не удалось проверить автозапуск");
            }
        });
        return () => { active = false; };
    }, [accountEmail, page, registered, autostartBusy, loggingOut]);

    const handleAutostart = async (enabled: boolean) => {
        if (autostartBusy || loggingOut || !autostartStatus?.supported) return;
        setAutostartBusy(true);
        setAutostartError("");
        try {
            const data = await invoke<AutostartStatus>("set_autostart_command", { enabled });
            setAutostartStatus(data);
        } catch (error) {
            setAutostartError(typeof error === "string" ? error : "Не удалось изменить автозапуск");
        } finally {
            setAutostartBusy(false);
        }
    };

    const computerName =
        running && status.pcName?.trim()
            ? status.pcName
            : "Не определён";

    const computerId =
        registered && status.pcId != null
            ? String(status.pcId)
            : "—";

    const connectionLabel = status.registrationError
        ? "Регистрация отклонена"
        : loading
        ? "Проверка подключения"
        : readError
            ? "Ошибка получения состояния"
            : !running
                ? "Служба не запущена"
                : registered
                    ? "Подключён к серверу"
                    : connected
                        ? "Ожидание регистрации"
                        : "Нет соединения с сервером";

    const videoLabel = !running
        ? "Недоступна"
        : streaming
            ? "Идёт трансляция"
            : status.videoRequested && registered
                ? "Запуск трансляции"
                : "Не запущена";

    const handleRename = async () => {
        const normalizedName = computerNameInput.trim();

        if (!normalizedName || normalizedName.length > 100) {
            setRenameError(true);
            setRenameMessage("Название должно содержать от 1 до 100 символов");
            return;
        }

        if (normalizedName === status.pcName) {
            setRenameError(false);
            setRenameMessage("Название не изменилось");
            return;
        }

        setRenaming(true);
        setRenameMessage("");
        setRenameError(false);

        try {
            const result = await invoke<RenameResult>("rename_pc", {
                requestId: crypto.randomUUID(),
                name: normalizedName,
            });

            setStatus((previous) => ({
                ...previous,
                pcName: result.name,
            }));

            setComputerNameInput(result.name);
            setRenameMessage("Название компьютера успешно изменено");
        } catch (error) {
            setRenameError(true);
            setRenameMessage(
                typeof error === "string"
                    ? error
                    : "Не удалось изменить название компьютера"
            );
        } finally {
            setRenaming(false);
        }
    };

    useEffect(() => {
        if (!restoring && (!accountEmail || status.registrationError)) {
            void invoke("show_main_window_command").catch(console.error);
        }
    }, [restoring, accountEmail, status.registrationError]);

    if (restoring) {
        return (
            <div className="flex min-h-screen items-center justify-center bg-[#f5f7fb] text-sm text-slate-600">
                Восстановление авторизации...
            </div>
        );
    }

    if (!accountEmail) {
        return (
            <AuthScreen
                initialError={restoreError}
                onAuthenticated={(email) => {
                    setRestoreError("");
                    setStatus(emptyStatus);
                    setLoading(true);
                    setAccountEmail(email);
                }}
            />
        );
    }


    return (
        <div className="flex h-screen min-h-[480px] overflow-hidden bg-[#f5f7fb] text-slate-800">
            <aside className="flex w-[190px] shrink-0 flex-col border-r border-slate-200 bg-white">
                <div className="flex items-center gap-3 px-4 pb-8 pt-7">
                    <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white">
                        <Monitor size={23} />
                    </div>

                    <div className="min-w-0">
                        <div className="text-sm font-extrabold text-slate-900">
                            Удалённый
                        </div>
                        <div className="text-xs font-semibold text-blue-600">
                            доступ
                        </div>
                    </div>
                </div>

                <nav className="space-y-1 px-3">
                    {navigation.map(({ id, title, icon: Icon }) => (
                        <button
                            key={id}
                            type="button"
                            onClick={() => setPage(id)}
                            className={`flex w-full items-center gap-3 rounded-xl px-3 py-3 text-left text-sm font-medium transition ${
                                page === id
                                    ? "bg-blue-50 font-semibold text-blue-700"
                                    : "text-slate-500 hover:bg-slate-50 hover:text-slate-800"
                            }`}
                        >
                            <Icon size={18} />
                            <span className="flex-1">{title}</span>
                            {page === id && <ChevronRight size={15} />}
                        </button>
                    ))}
                </nav>

                <div className="mt-auto px-4 pb-5">
                    <div className="mb-4 border-t border-slate-100 pt-4">
                        <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                            Аккаунт
                        </p>

                        <p
                            title={accountEmail}
                            className="mt-2 truncate text-xs font-semibold text-slate-700"
                        >
                            {accountEmail}
                        </p>

                        <button
                            type="button"
                            disabled={loggingOut || renaming || autostartBusy}
                            onClick={() => void handleLogout()}
                            className="mt-3 flex w-full items-center gap-2 rounded-xl px-2 py-2 text-left text-xs font-semibold text-red-600 transition hover:bg-red-50 disabled:opacity-50"
                        >
                            <LogOut size={17} />
                            {loggingOut ? "Выход..." : "Выйти из аккаунта"}
                        </button>

                        {logoutError && (
                            <p role="alert" className="mt-2 break-words text-xs text-red-600">
                                {logoutError}
                            </p>
                        )}
                    </div>
                    <div className="flex items-start gap-2 rounded-xl bg-slate-50 p-3">
                        {registered ? (
                            <CheckCircle2
                                size={17}
                                className="mt-0.5 shrink-0 text-emerald-600"
                            />
                        ) : (
                            <CircleAlert
                                size={17}
                                className="mt-0.5 shrink-0 text-amber-600"
                            />
                        )}

                        <span className="text-xs leading-5 text-slate-600">
                            {registered ? "Связь установлена" : "Нет подключения"}
                        </span>
                    </div>

                    <p className="mt-4 text-center text-[11px] text-slate-400">
                        Версия 0.1.0
                    </p>
                </div>
            </aside>

            <div className="flex min-w-0 flex-1 flex-col">
                <header className="flex h-[62px] shrink-0 items-center justify-between border-b border-slate-200 bg-white px-6">
                    <span className="text-sm font-semibold text-slate-800">
                        {navigation.find((item) => item.id === page)?.title}
                    </span>

                    <div
                        className={`flex items-center gap-2 rounded-full px-3 py-1.5 text-xs font-semibold ${
                            registered
                                ? "bg-emerald-50 text-emerald-700"
                                : "bg-amber-50 text-amber-700"
                        }`}
                    >
                        <span
                            className={`h-2 w-2 rounded-full ${
                                registered ? "bg-emerald-500" : "bg-amber-500"
                            }`}
                        />
                        {registered ? "Подключён" : "Не подключён"}
                    </div>
                </header>

                <main className="min-h-0 flex-1 overflow-y-auto p-6">
                    {page === "home" && (
                        <div className="mx-auto max-w-[700px] space-y-4">
                            <div>
                                <h1 className="text-2xl font-extrabold text-slate-900">
                                    Мой компьютер
                                </h1>
                                <p className="mt-1 text-sm text-slate-500">
                                    Основная информация о подключении
                                </p>
                            </div>

                            <Card>
                                <div className="flex items-center gap-4">
                                    <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl bg-blue-50 text-blue-600">
                                        <Monitor size={28} />
                                    </div>

                                    <div className="min-w-0">
                                        <h2 className="break-words text-xl font-extrabold text-slate-900">
                                            {computerName}
                                        </h2>
                                        <p className="mt-1 text-xs text-slate-500">
                                            Идентификатор: {computerId}
                                        </p>
                                    </div>
                                </div>

                                <div
                                    className={`mt-5 flex items-center gap-3 rounded-xl p-3 ${
                                        registered
                                            ? "bg-emerald-50 text-emerald-800"
                                            : "bg-amber-50 text-amber-800"
                                    }`}
                                >
                                    {registered ? (
                                        <Wifi size={20} className="shrink-0" />
                                    ) : (
                                        <WifiOff size={20} className="shrink-0" />
                                    )}

                                    <span className="text-sm font-semibold">
                                        {connectionLabel}
                                    </span>
                                </div>
                            </Card>

                            {status.registrationError && (
                                <div
                                    role="alert"
                                    className="flex items-start gap-3 rounded-2xl border border-red-200 bg-red-50 p-4 text-red-700"
                                >
                                    <CircleAlert
                                        size={22}
                                        className="mt-0.5 shrink-0"
                                    />

                                    <div>
                                        <p className="text-sm font-bold">
                                            Не удалось зарегистрировать компьютер
                                        </p>

                                        <p className="mt-1 text-xs leading-5">
                                            {status.registrationError}
                                        </p>

                                        <p className="mt-2 text-xs leading-5">
                                            Проверьте принадлежность устройства
                                            вашему аккаунту.
                                        </p>

                                        <button
                                            type="button"
                                            disabled={loggingOut || renaming || autostartBusy}
                                            onClick={() => void handleLogout()}
                                            className="mt-3 rounded-lg bg-red-600 px-4 py-2 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                                        >
                                            {loggingOut
                                                ? "Выход..."
                                                : "Вернуться ко входу"}
                                        </button>
                                    </div>
                                </div>
                            )}


                            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                                <Card>
                                    <div className="flex items-center gap-2 text-slate-500">
                                        <Activity size={19} />
                                        <span className="text-xs font-semibold">
                                            Регистрация
                                        </span>
                                    </div>

                                    <p className="mt-4 text-base font-bold text-slate-900">
                                        {registered
                                            ? "Подтверждена"
                                            : running
                                                ? "Не подтверждена"
                                                : "Недоступна"}
                                    </p>
                                </Card>

                                <Card>
                                    <div className="flex items-center gap-2 text-slate-500">
                                        <Video size={19} />
                                        <span className="text-xs font-semibold">
                                            Видеотрансляция
                                        </span>
                                    </div>

                                    <p className="mt-4 text-base font-bold text-slate-900">
                                        {videoLabel}
                                    </p>
                                </Card>
                            </div>

                            <p className="px-1 text-xs leading-5 text-slate-400">
                                Состояние обновляется автоматически каждые 3 секунды.
                                Управление компьютером выполняется через веб-платформу.
                            </p>
                        </div>
                    )}

                    {page === "settings" && (
                        <div className="mx-auto max-w-[700px] space-y-4">
                            <div>
                                <h1 className="text-2xl font-extrabold text-slate-900">
                                    Настройки
                                </h1>
                                <p className="mt-1 text-sm text-slate-500">
                                    Основные параметры приложения
                                </p>
                            </div>

                            <Card>
                                <h2 className="text-base font-bold text-slate-900">
                                    Имя компьютера
                                </h2>

                                <label
                                    htmlFor="computer-name"
                                    className="mt-5 block text-xs font-semibold text-slate-600"
                                >
                                    Новое название
                                </label>

                                <input
                                    id="computer-name"
                                    type="text"
                                    maxLength={100}
                                    value={computerNameInput}
                                    disabled={!registered || renaming || loggingOut}
                                    onChange={(event) => {
                                        setComputerNameInput(event.target.value);
                                        setRenameMessage("");
                                    }}
                                    onKeyDown={(event) => {
                                        if (event.key === "Enter" && !renaming && !loggingOut && registered) {
                                            void handleRename();
                                        }
                                    }}
                                    placeholder="Введите название компьютера"
                                    className="mt-2 w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-sm text-slate-800 outline-none transition focus:border-blue-500 disabled:cursor-not-allowed disabled:bg-slate-50 disabled:text-slate-400"
                                />

                                <button
                                    type="button"
                                    onClick={() => void handleRename()}
                                    disabled={!registered || renaming || loggingOut || !computerNameInput.trim()}
                                    className="mt-4 rounded-xl bg-blue-600 px-5 py-3 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:bg-slate-300"
                                >
                                    {renaming ? "Сохранение..." : "Сохранить"}
                                </button>

                                {renameMessage && (
                                    <p
                                        className={`mt-3 text-xs leading-5 ${
                                            renameError
                                                ? "text-red-600"
                                                : "text-emerald-600"
                                        }`}
                                    >
                                        {renameMessage}
                                    </p>
                                )}

                                {!registered && (
                                    <p className="mt-3 text-xs leading-5 text-amber-600">
                                        Для изменения названия компьютер должен быть
                                        подключён и зарегистрирован на сервере.
                                    </p>
                                )}

                                <p className="mt-3 text-xs leading-5 text-slate-500">
                                    Новое название будет сохранено на сервере и
                                    отображено в приложении.
                                </p>
                            </Card>

                            <Card>
                                <h2 className="text-base font-bold text-slate-900">
                                    Работа в Windows
                                </h2>

                                <Detail
                                    label="Фоновая служба"
                                    value={running ? "Запущена" : "Не запущена"}
                                />

                                <div className="border-b border-slate-100 py-3">
                                    <div className="flex items-center justify-between gap-3">
                                        <div>
                                            <p className="text-sm font-semibold text-slate-800">
                                                Запускать RemoDesk при входе в Windows
                                            </p>
                                            <p className="mt-1 text-xs leading-5 text-slate-500">
                                                Приложение будет запускаться вместе с Windows.
                                                Включайте только на своём компьютере.
                                            </p>
                                        </div>
                                        <button
                                            type="button"
                                            role="switch"
                                            aria-label="Запускать RemoDesk при входе в Windows"
                                            aria-checked={autostartStatus?.enabled ?? false}
                                            disabled={autostartBusy || loggingOut || !autostartStatus?.supported || (!autostartStatus.enabled && !autostartStatus.canEnable)}
                                            onClick={() => void handleAutostart(!autostartStatus?.enabled)}
                                            className={`relative h-6 w-11 shrink-0 rounded-full transition disabled:opacity-50 ${autostartStatus?.enabled ? "bg-blue-600" : "bg-slate-300"}`}
                                        >
                                            <span className={`absolute left-0.5 top-0.5 h-5 w-5 rounded-full bg-white shadow transition-transform ${autostartStatus?.enabled ? "translate-x-5" : ""}`} />
                                        </button>
                                    </div>
                                    {autostartStatus?.supported === false && (
                                        <p className="mt-2 text-xs text-slate-500">
                                            Автозапуск доступен в собранной версии приложения.
                                        </p>
                                    )}
                                    {autostartStatus?.supported && !autostartStatus.enabled && !autostartStatus.canEnable && (
                                        <p className="mt-2 text-xs text-amber-600">
                                            Для включения требуется сохранённая авторизация и подключение к серверу.
                                        </p>
                                    )}
                                    {autostartError && (
                                        <p role="alert" className="mt-2 text-xs text-red-600">{autostartError}</p>
                                    )}
                                </div>

                                <Detail
                                    label="Системный трей"
                                    value="Включён"
                                />

                                <p className="mt-3 text-xs leading-5 text-slate-500">
                                    При закрытии окна приложение продолжает
                                    работать в системном трее. Для полного
                                    завершения работы воспользуйтесь меню
                                    иконки RemoDesk в области уведомлений.
                                </p>
                            </Card>
                        </div>
                    )}

                    {page === "about" && (
                        <div className="mx-auto max-w-[700px] space-y-4">
                            <div>
                                <h1 className="text-2xl font-extrabold text-slate-900">
                                    О программе
                                </h1>
                                <p className="mt-1 text-sm text-slate-500">
                                    Сведения о приложении
                                </p>
                            </div>

                            <Card>
                                <div className="flex items-center gap-4">
                                    <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-blue-600 text-white">
                                        <Monitor size={28} />
                                    </div>

                                    <div>
                                        <h2 className="text-lg font-extrabold text-slate-900">
                                            Удалённый доступ
                                        </h2>
                                        <p className="mt-1 text-xs text-slate-500">
                                            Приложение для Windows
                                        </p>
                                    </div>
                                </div>

                                <div className="mt-6">
                                    <Detail label="Версия" value="0.1.0" />

                                    <Detail
                                        label="Назначение"
                                        value="Подключение компьютера к серверу"
                                    />

                                    <Detail
                                        label="Фоновая служба"
                                        value={running ? "Работает" : "Недоступна"}
                                    />

                                    <Detail
                                        label="Идентификатор процесса"
                                        value={
                                            running && status.processId != null
                                                ? String(status.processId)
                                                : "—"
                                        }
                                    />
                                </div>
                            </Card>
                        </div>
                    )}
                </main>
            </div>
        </div>
    );
}
