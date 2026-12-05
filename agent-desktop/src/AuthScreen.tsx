import { useState } from "react";
import type { FormEvent } from "react";
import { invoke } from "@tauri-apps/api/core";
import {
    Monitor,
    Mail,
    LockKeyhole,
    UserRound,
    Eye,
    EyeOff,
    LoaderCircle,
    ArrowLeft,
    CircleAlert,
    CheckCircle2,
} from "lucide-react";

type AuthMode = "login" | "register" | "verify" | "forgot" | "reset";

type AuthScreenProps = {
    onAuthenticated: (email: string) => void;
};

const inputClass =
    "w-full rounded-xl border border-slate-200 bg-white py-3 pl-11 pr-4 text-sm text-slate-800 outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100 disabled:bg-slate-50";

export default function AuthScreen({
    onAuthenticated,
}: AuthScreenProps) {
    const [mode, setMode] = useState<AuthMode>("login");
    const [email, setEmail] = useState("");
    const [displayName, setDisplayName] = useState("");
    const [password, setPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");
    const [verificationToken, setVerificationToken] = useState("");
    const [showPassword, setShowPassword] = useState(false);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [message, setMessage] = useState("");

    const changeMode = (nextMode: AuthMode) => {
        setMode(nextMode);
        setError("");
        setMessage("");
        setPassword("");
        setConfirmPassword("");
        setVerificationToken("");
        setShowPassword(false);
    };

    const handleSubmit = async (
        event: FormEvent<HTMLFormElement>
    ) => {
        event.preventDefault();

        if (busy) return;

        setError("");
        setMessage("");

        if ((mode === "register" || mode === "reset") && password !== confirmPassword) {
            setError("Пароли не совпадают");
            return;
        }

        setBusy(true);

        try {
            if (mode === "login") {
                await invoke("login_command", {
                    email: email.trim(),
                    password,
                });

                setPassword("");
                onAuthenticated(email.trim().toLowerCase());
                return;
            }

            if (mode === "register") {
                await invoke("register_command", {
                    email: email.trim(),
                    displayName: displayName.trim(),
                    password,
                    confirmPassword,
                });

                changeMode("verify");
                setMessage(
                    "Аккаунт создан. Для входа необходимо подтвердить электронную почту."
                );
                return;
            }

            if (mode === "forgot") {
                await invoke("forgot_password_command", {
                    email: email.trim(),
                });

                changeMode("reset");
                setMessage(
                    "Если аккаунт существует, используйте токен восстановления из письма."
                );
                return;
            }

            if (mode === "reset") {
                await invoke("reset_password_command", {
                    token: verificationToken.trim(),
                    newPassword: password,
                    confirmPassword,
                });

                changeMode("login");
                setMessage(
                    "Пароль успешно изменён. Войдите с новым паролем."
                );
                return;
            }

            await invoke("verify_email_command", {
                token: verificationToken.trim(),
            });

            changeMode("login");
            setMessage(
                "Электронная почта подтверждена. Теперь вы можете войти."
            );
        } catch (reason) {
            setError(
                typeof reason === "string"
                    ? reason
                    : "Не удалось выполнить запрос"
            );
        } finally {
            setBusy(false);
        }
    };

    const title =
        mode === "login"
            ? "Вход в аккаунт"
            : mode === "register"
                ? "Создание аккаунта"
                : mode === "verify"
                    ? "Подтверждение почты"
                    : mode === "forgot"
                        ? "Восстановление пароля"
                        : "Новый пароль";

    return (
        <div className="flex min-h-screen items-center justify-center bg-[#f5f7fb] px-5 py-8">
            <div className="w-full max-w-[410px]">
                <div className="mb-7 flex flex-col items-center">
                    <div className="flex h-16 w-16 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-200">
                        <Monitor size={32} />
                    </div>

                    <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-slate-900">
                        RemoDesk
                    </h1>

                    <p className="mt-1 text-sm text-slate-500">
                        Удалённый доступ к компьютеру
                    </p>
                </div>

                <div className="rounded-2xl border border-slate-200 bg-white p-7 shadow-sm">
                    <h2 className="text-xl font-extrabold text-slate-900">
                        {title}
                    </h2>

                    <p className="mb-6 mt-2 text-sm leading-6 text-slate-500">
                        {mode === "login"
                            ? "Используйте существующий аккаунт RemoDesk"
                            : mode === "register"
                                ? "Создайте единый аккаунт для сайта и приложения"
                                : mode === "verify"
                                    ? "Введите токен подтверждения электронной почты"
                                    : mode === "forgot"
                                        ? "Укажите электронную почту вашего аккаунта"
                                        : "Введите токен восстановления и новый пароль"}
                    </p>

                    <form
                        onSubmit={handleSubmit}
                        className="space-y-4"
                    >
                        {mode === "register" && (
                            <div>
                                <label
                                    htmlFor="auth-name"
                                    className="mb-2 block text-xs font-semibold text-slate-600"
                                >
                                    Ваше имя
                                </label>

                                <div className="relative">
                                    <UserRound
                                        size={18}
                                        className="absolute left-4 top-3.5 text-slate-400"
                                    />

                                    <input
                                        id="auth-name"
                                        type="text"
                                        value={displayName}
                                        onChange={(event) =>
                                            setDisplayName(event.target.value)
                                        }
                                        maxLength={100}
                                        autoComplete="name"
                                        placeholder="Введите ваше имя"
                                        disabled={busy}
                                        required
                                        className={inputClass}
                                    />
                                </div>
                            </div>
                        )}

                        {(mode === "login" || mode === "register" || mode === "forgot") && (
                            <>
                                <div>
                                    <label
                                        htmlFor="auth-email"
                                        className="mb-2 block text-xs font-semibold text-slate-600"
                                    >
                                        Электронная почта
                                    </label>

                                    <div className="relative">
                                        <Mail
                                            size={18}
                                            className="absolute left-4 top-3.5 text-slate-400"
                                        />

                                        <input
                                            id="auth-email"
                                            type="email"
                                            value={email}
                                            onChange={(event) =>
                                                setEmail(event.target.value)
                                            }
                                            maxLength={254}
                                            autoComplete="email"
                                            placeholder="example@mail.ru"
                                            disabled={busy}
                                            required
                                            className={inputClass}
                                        />
                                    </div>
                                </div>

                            </>
                        )}

                        {(mode === "login" || mode === "register" || mode === "reset") && (
                            <>

                                <div>
                                    <label
                                        htmlFor="auth-password"
                                        className="mb-2 block text-xs font-semibold text-slate-600"
                                    >
                                        Пароль
                                    </label>

                                    <div className="relative">
                                        <LockKeyhole
                                            size={18}
                                            className="absolute left-4 top-3.5 text-slate-400"
                                        />

                                        <input
                                            id="auth-password"
                                            type={showPassword ? "text" : "password"}
                                            value={password}
                                            onChange={(event) =>
                                                setPassword(event.target.value)
                                            }
                                            minLength={mode !== "login" ? 12 : undefined}
                                            maxLength={mode === "login" ? 255 : 64}
                                            autoComplete={
                                                mode !== "login"
                                                    ? "new-password"
                                                    : "current-password"
                                            }
                                            placeholder="Введите пароль"
                                            disabled={busy}
                                            required
                                            className={`${inputClass} !pr-12`}
                                        />

                                        <button
                                            type="button"
                                            aria-label={
                                                showPassword
                                                    ? "Скрыть пароль"
                                                    : "Показать пароль"
                                            }
                                            onClick={() =>
                                                setShowPassword(!showPassword)
                                            }
                                            className="absolute right-4 top-3.5 text-slate-400 hover:text-slate-700"
                                        >
                                            {showPassword
                                                ? <EyeOff size={18} />
                                                : <Eye size={18} />}
                                        </button>
                                    </div>
                                </div>
                            </>
                        )}

                        {(mode === "register" || mode === "reset") && (
                            <div>
                                <label
                                    htmlFor="auth-confirm"
                                    className="mb-2 block text-xs font-semibold text-slate-600"
                                >
                                    Подтверждение пароля
                                </label>

                                <div className="relative">
                                    <LockKeyhole
                                        size={18}
                                        className="absolute left-4 top-3.5 text-slate-400"
                                    />

                                    <input
                                        id="auth-confirm"
                                        type={showPassword ? "text" : "password"}
                                        value={confirmPassword}
                                        onChange={(event) =>
                                            setConfirmPassword(event.target.value)
                                        }
                                        minLength={12}
                                        maxLength={64}
                                        autoComplete="new-password"
                                        placeholder="Повторите пароль"
                                        disabled={busy}
                                        required
                                        className={inputClass}
                                    />
                                </div>

                                <p className="mt-2 text-xs leading-5 text-slate-500">
                                    От 12 до 64 символов, строчные и заглавные
                                    буквы, цифра и специальный символ.
                                </p>
                            </div>
                        )}

                        {(mode === "verify" || mode === "reset") && (
                            <div>
                                <label
                                    htmlFor="verification-token"
                                    className="mb-2 block text-xs font-semibold text-slate-600"
                                >
                                    {mode === "reset" ? "Токен восстановления" : "Токен подтверждения"}
                                </label>

                                <textarea
                                    id="verification-token"
                                    value={verificationToken}
                                    onChange={(event) =>
                                        setVerificationToken(event.target.value)
                                    }
                                    minLength={32}
                                    maxLength={512}
                                    rows={3}
                                    disabled={busy}
                                    required
                                    placeholder="Введите токен"
                                    className="w-full resize-none rounded-xl border border-slate-200 px-4 py-3 text-sm outline-none focus:border-blue-500"
                                />
                            </div>
                        )}

                        {mode === "login" && (
                            <div className="text-right">
                                <button
                                    type="button"
                                    disabled={busy}
                                    onClick={() => changeMode("forgot")}
                                    className="text-xs font-semibold text-blue-600 hover:text-blue-700"
                                >
                                    Забыли пароль?
                                </button>
                            </div>
                        )}

                        {mode === "forgot" && (
                            <div className="text-center">
                                <button
                                    type="button"
                                    disabled={busy}
                                    onClick={() => changeMode("reset")}
                                    className="text-xs font-semibold text-blue-600 hover:text-blue-700"
                                >
                                    Уже есть токен восстановления?
                                </button>
                            </div>
                        )}

                        {error && (
                            <div
                                role="alert"
                                className="flex items-start gap-2 rounded-xl bg-red-50 p-3 text-xs leading-5 text-red-700"
                            >
                                <CircleAlert
                                    size={17}
                                    className="shrink-0"
                                />
                                <span>{error}</span>
                            </div>
                        )}

                        {message && (
                            <div
                                role="status"
                                className="flex items-start gap-2 rounded-xl bg-emerald-50 p-3 text-xs leading-5 text-emerald-700"
                            >
                                <CheckCircle2
                                    size={17}
                                    className="shrink-0"
                                />
                                <span>{message}</span>
                            </div>
                        )}

                        <button
                            type="submit"
                            disabled={busy}
                            className="flex w-full items-center justify-center gap-2 rounded-xl bg-blue-600 px-4 py-3 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                            {busy && (
                                <LoaderCircle
                                    size={18}
                                    className="animate-spin"
                                />
                            )}

                            {busy
                                ? "Подождите..."
                                : mode === "login"
                                    ? "Войти"
                                    : mode === "register"
                                        ? "Зарегистрироваться"
                                        : mode === "verify"
                                            ? "Подтвердить почту"
                                            : mode === "forgot"
                                                ? "Восстановить пароль"
                                                : "Сохранить новый пароль"}
                        </button>
                    </form>

                    <div className="mt-6 border-t border-slate-100 pt-5">
                        {mode === "login" ? (
                            <div className="space-y-3 text-center text-sm">
                                <p className="text-slate-500">
                                    Нет аккаунта?{" "}
                                    <button
                                        type="button"
                                        disabled={busy}
                                        onClick={() => changeMode("register")}
                                        className="font-semibold text-blue-600 hover:text-blue-700"
                                    >
                                        Создать аккаунт
                                    </button>
                                </p>

                                <button
                                    type="button"
                                    disabled={busy}
                                    onClick={() => changeMode("verify")}
                                    className="text-xs font-medium text-slate-500 hover:text-blue-600"
                                >
                                    Подтвердить электронную почту
                                </button>
                            </div>
                        ) : (
                            <button
                                type="button"
                                disabled={busy}
                                onClick={() => changeMode("login")}
                                className="flex w-full items-center justify-center gap-2 text-sm font-semibold text-blue-600 hover:text-blue-700"
                            >
                                <ArrowLeft size={16} />
                                Вернуться ко входу
                            </button>
                        )}
                    </div>
                </div>

                <p className="mt-5 text-center text-xs text-slate-400">
                    RemoDesk Desktop · Версия 0.1.0
                </p>
            </div>
        </div>
    );
}