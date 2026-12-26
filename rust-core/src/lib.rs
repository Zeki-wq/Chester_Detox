use serde::{Deserialize, Serialize};

/// Immutable system packages that must NEVER be blocked for user safety (calling, 112, UI, IME).
const ALWAYS_SAFE_PACKAGES: &[&str] = &[
    "com.chester.detox",
    "com.android.systemui",
    "com.android.incallui",
    "com.samsung.android.incallui",
    "com.google.android.dialer",
    "com.android.dialer",
    "com.samsung.android.dialer",
    "com.android.phone",
    "com.android.server.telecom",
    "com.android.emergency",
    "com.google.android.inputmethod.latin",
    "com.samsung.android.honeyboard",
    "com.swiftkey.swiftkeyconfigurator",
    "com.touchtype.swiftkey",
];

/// Settings & installer packages watched when Strict Anti-Bypass mode is active.
const SETTINGS_PACKAGES: &[&str] = &[
    "com.android.settings",
    "com.android.packageinstaller",
    "com.google.android.packageinstaller",
    "com.samsung.android.packageinstaller",
    "com.miui.securitycenter",
    "com.coloros.safecenter",
];

/// Keywords inside Settings / Installer screens indicating an attempt to bypass Chester Detox.
const BYPASS_KEYWORDS: &[&str] = &[
    "chester detox",
    "chester.detox",
    "durmaya zorla",
    "zorla durdur",
    "force stop",
    "kaldır",
    "uninstall",
    "erişilebilirlik",
    "accessibility",
    "cihaz yöneticisi",
    "device admin",
    "kullanım erişimi",
    "usage access",
];

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DetoxPolicy {
    /// Daily total screen-time limit in minutes (e.g., 120 = 2 hours).
    pub daily_limit_minutes: u32,
    /// User-approved essential apps that stay unlocked after daily limit is reached.
    pub essential_packages: Vec<String>,
    /// System default dialer / SMS / launcher packages detected dynamically at runtime.
    pub system_essential_packages: Vec<String>,
    /// Prevent Force Stop / Uninstall / Settings bypass / Self-limit raising while locked.
    pub strict_mode: bool,
    /// Night sleep lock window (e.g. 23:30 -> 07:00).
    pub night_lock_enabled: bool,
    pub night_start_minute: u16,
    pub night_end_minute: u16,
    /// User manually triggered "Şimdi Zorunlu Moda Geç".
    pub manual_essential_lock: bool,
    /// Deep Focus temporary lock expiration timestamp (monotonic elapsedRealtime ms, 0 = inactive).
    #[serde(default)]
    pub focus_lock_until_elapsed_ms: i64,
    /// Optional salted FNV-1a hash of 4-digit emergency/accountability PIN.
    pub pin_hash: Option<u64>,
}

impl Default for DetoxPolicy {
    fn default() -> Self {
        Self {
            daily_limit_minutes: 120,
            essential_packages: vec![
                "com.google.android.dialer".into(),
                "com.android.dialer".into(),
                "com.samsung.android.dialer".into(),
                "com.google.android.apps.messaging".into(),
                "com.samsung.android.messaging".into(),
                "com.android.mms".into(),
                "com.google.android.apps.maps".into(),
                "com.android.camera".into(),
                "com.android.camera2".into(),
                "com.sec.android.app.camera".into(),
                "com.google.android.GoogleCamera".into(),
            ],
            system_essential_packages: Vec::new(),
            strict_mode: true,
            night_lock_enabled: true,
            night_start_minute: 23 * 60 + 30,
            night_end_minute: 7 * 60,
            manual_essential_lock: false,
            focus_lock_until_elapsed_ms: 0,
            pin_hash: None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AccessRequest {
    pub package_name: String,
    /// Total screen time used today in seconds.
    pub used_seconds_today: u64,
    /// Current local time as minutes since midnight (0..1439).
    pub current_minute_of_day: u16,
    /// Current monotonic `SystemClock.elapsedRealtime()` in milliseconds.
    #[serde(default)]
    pub now_elapsed_ms: i64,
    /// Optional lowercase window text snippet (for Settings anti-bypass inspection).
    pub window_text_hint: String,
    /// True if monotonic clock guard detected manual wall-clock rollback.
    pub clock_tampered: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum BlockReason {
    None,
    DailyLimitReached,
    FocusSessionActive,
    NightLockActive,
    ManualEssentialMode,
    AntiBypassProtection,
    ClockTamperLock,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AccessDecision {
    pub allow: bool,
    pub essential_mode_active: bool,
    pub warn_near_limit: bool,
    pub remaining_seconds: u64,
    pub minutes_until_unlock: u32,
    pub focus_remaining_minutes: u32,
    pub reason: BlockReason,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClockAnchor {
    pub wall_ms: i64,
    pub elapsed_ms: i64,
}

/// Evaluates in microseconds whether a foreground package is allowed or must be blocked.
pub fn evaluate_access(policy: &DetoxPolicy, req: &AccessRequest) -> AccessDecision {
    let limit_secs = (policy.daily_limit_minutes.max(1) as u64) * 60;
    let remaining_seconds = limit_secs.saturating_sub(req.used_seconds_today);
    let daily_exceeded = req.used_seconds_today >= limit_secs;

    let focus_active =
        policy.focus_lock_until_elapsed_ms > 0 && req.now_elapsed_ms < policy.focus_lock_until_elapsed_ms;
    let focus_remaining_minutes = if focus_active {
        (((policy.focus_lock_until_elapsed_ms - req.now_elapsed_ms) + 59_999) / 60_000).max(1) as u32
    } else {
        0
    };

    let night_active = policy.night_lock_enabled
        && is_in_night_window(
            req.current_minute_of_day,
            policy.night_start_minute,
            policy.night_end_minute,
        );

    let essential_mode_active =
        daily_exceeded || focus_active || night_active || policy.manual_essential_lock || req.clock_tampered;

    let minutes_until_unlock = if focus_active && !daily_exceeded && !night_active {
        focus_remaining_minutes
    } else if night_active && !daily_exceeded {
        minutes_until_minute(req.current_minute_of_day, policy.night_end_minute)
    } else {
        1440u32.saturating_sub(req.current_minute_of_day as u32)
    };

    let warn_near_limit = !essential_mode_active
        && limit_secs > 0
        && req.used_seconds_today * 100 >= limit_secs * 80;

    let pkg = req.package_name.trim();

    // 1. Always permit safety-critical packages (calling, 112, system UI, IME, Chester Detox itself)
    if pkg.is_empty() || is_always_safe(pkg) {
        return AccessDecision {
            allow: true,
            essential_mode_active,
            warn_near_limit,
            remaining_seconds,
            minutes_until_unlock,
            focus_remaining_minutes,
            reason: BlockReason::None,
        };
    }

    // 2. Strict Mode Anti-Bypass Protection: guard Settings / Package Installer against Force Stop & Uninstall
    if essential_mode_active && policy.strict_mode && is_settings_package(pkg) {
        let hint_lower = req.window_text_hint.to_lowercase();
        let trying_bypass =
            hint_lower.is_empty() || BYPASS_KEYWORDS.iter().any(|kw| hint_lower.contains(kw));
        if trying_bypass {
            return AccessDecision {
                allow: false,
                essential_mode_active: true,
                warn_near_limit: false,
                remaining_seconds,
                minutes_until_unlock,
                focus_remaining_minutes,
                reason: BlockReason::AntiBypassProtection,
            };
        }
    }

    // 3. If Essential-Only mode is not active yet, allow normal use
    if !essential_mode_active {
        return AccessDecision {
            allow: true,
            essential_mode_active: false,
            warn_near_limit,
            remaining_seconds,
            minutes_until_unlock: 0,
            focus_remaining_minutes: 0,
            reason: BlockReason::None,
        };
    }

    // 4. Essential-Only mode IS active: allow ONLY whitelisted essential apps!
    if is_essential_package(policy, pkg) {
        return AccessDecision {
            allow: true,
            essential_mode_active: true,
            warn_near_limit: false,
            remaining_seconds,
            minutes_until_unlock,
            focus_remaining_minutes,
            reason: BlockReason::None,
        };
    }

    // 5. Block all non-essential apps (Instagram, TikTok, YouTube, games, etc.)
    let reason = if req.clock_tampered {
        BlockReason::ClockTamperLock
    } else if focus_active {
        BlockReason::FocusSessionActive
    } else if daily_exceeded {
        BlockReason::DailyLimitReached
    } else if policy.manual_essential_lock {
        BlockReason::ManualEssentialMode
    } else {
        BlockReason::NightLockActive
    };

    AccessDecision {
        allow: false,
        essential_mode_active: true,
        warn_near_limit: false,
        remaining_seconds: 0,
        minutes_until_unlock,
        focus_remaining_minutes,
        reason,
    }
}

/// Strict Mode Self-Tamper Guard:
/// When locked in Strict Mode, prevents the user from weakening their own rules
/// (raising the daily limit, turning off strict mode, disabling night lock, or whitelisting more apps).
/// Tightening rules (lowering limit, enabling protections) is ALWAYS allowed.
pub fn is_policy_change_allowed(
    current: &DetoxPolicy,
    proposed: &DetoxPolicy,
    is_currently_locked: bool,
) -> bool {
    if !is_currently_locked || !current.strict_mode {
        return true;
    }
    if proposed.daily_limit_minutes > current.daily_limit_minutes {
        return false;
    }
    if !proposed.strict_mode {
        return false;
    }
    if current.night_lock_enabled && !proposed.night_lock_enabled {
        return false;
    }
    if proposed.essential_packages.len() > current.essential_packages.len() {
        return false;
    }
    // Check if any new package was added to essentials while locked
    for pkg in &proposed.essential_packages {
        if !current
            .essential_packages
            .iter()
            .any(|p| p.eq_ignore_ascii_case(pkg))
        {
            return false;
        }
    }
    true
}

/// Semantic version comparison for in-app GitHub Releases auto-updater (e.g. "v1.2.0" > "1.1.9").
pub fn is_newer_version(current: &str, latest: &str) -> bool {
    let parse = |s: &str| -> (u32, u32, u32) {
        let clean = s.trim().trim_start_matches(['v', 'V']);
        let main = clean.split('-').next().unwrap_or(clean);
        let mut parts = main.split('.').map(|p| p.parse::<u32>().unwrap_or(0));
        (
            parts.next().unwrap_or(0),
            parts.next().unwrap_or(0),
            parts.next().unwrap_or(0),
        )
    };
    parse(latest) > parse(current)
}

pub fn is_always_safe(pkg: &str) -> bool {
    ALWAYS_SAFE_PACKAGES
        .iter()
        .any(|p| p.eq_ignore_ascii_case(pkg))
        || pkg.contains("incallui")
        || pkg.contains("emergency")
        || pkg.contains("inputmethod")
}

pub fn is_settings_package(pkg: &str) -> bool {
    SETTINGS_PACKAGES
        .iter()
        .any(|p| p.eq_ignore_ascii_case(pkg))
}

pub fn is_essential_package(policy: &DetoxPolicy, pkg: &str) -> bool {
    policy
        .essential_packages
        .iter()
        .any(|p| p.eq_ignore_ascii_case(pkg))
        || policy
            .system_essential_packages
            .iter()
            .any(|p| p.eq_ignore_ascii_case(pkg))
}

/// Handles midnight wrap-around windows cleanly (e.g. 23:30 -> 07:00).
pub fn is_in_night_window(now: u16, start: u16, end: u16) -> bool {
    if start == end {
        return false;
    }
    if start < end {
        now >= start && now < end
    } else {
        now >= start || now < end
    }
}

pub fn minutes_until_minute(now: u16, target: u16) -> u32 {
    let now = now as u32;
    let target = target as u32;
    if target >= now {
        target - now
    } else {
        (1440 - now) + target
    }
}

/// Detects if user rolled back the system wall clock to cheat the daily timer.
pub fn detect_clock_tamper(anchor: &ClockAnchor, now_wall_ms: i64, now_elapsed_ms: i64) -> bool {
    if now_elapsed_ms < anchor.elapsed_ms {
        return false;
    }
    let elapsed_delta = now_elapsed_ms - anchor.elapsed_ms;
    let expected_wall = anchor.wall_ms.saturating_add(elapsed_delta);
    let drift_ms = expected_wall - now_wall_ms;
    drift_ms > 10 * 60 * 1000
}

/// Salted FNV-1a 64-bit hash for local 4-digit PIN (never stores plain PIN).
pub fn hash_pin(pin: &str) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for b in b"chester-detox-pin-v1:".iter().chain(pin.as_bytes().iter()) {
        hash ^= *b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

pub fn verify_pin(pin: &str, expected_hash: u64) -> bool {
    hash_pin(pin) == expected_hash
}

pub fn evaluate_json(policy_json: &str, request_json: &str) -> String {
    let policy: DetoxPolicy = serde_json::from_str(policy_json).unwrap_or_default();
    let req: AccessRequest = match serde_json::from_str(request_json) {
        Ok(r) => r,
        Err(_) => {
            return serde_json::to_string(&AccessDecision {
                allow: true,
                essential_mode_active: false,
                warn_near_limit: false,
                remaining_seconds: 0,
                minutes_until_unlock: 0,
                focus_remaining_minutes: 0,
                reason: BlockReason::None,
            })
            .unwrap_or_default();
        }
    };
    let decision = evaluate_access(&policy, &req);
    serde_json::to_string(&decision).unwrap_or_default()
}

// --- Android JNI Bridge (compiled for Android ARM64 / ARMv7 / x86_64 targets) ---
#[cfg(target_os = "android")]
pub mod android_jni {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jboolean, jlong, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;

    #[no_mangle]
    pub extern "system" fn Java_com_chester_detox_engine_RustCoreBridge_nativeEvaluate(
        mut env: JNIEnv,
        _class: JClass,
        policy_json: JString,
        request_json: JString,
    ) -> jstring {
        let p: String = env.get_string(&policy_json).map(|s| s.into()).unwrap_or_default();
        let r: String = env.get_string(&request_json).map(|s| s.into()).unwrap_or_default();
        let out = evaluate_json(&p, &r);
        env.new_string(out)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }

    #[no_mangle]
    pub extern "system" fn Java_com_chester_detox_engine_RustCoreBridge_nativeCanModifyPolicy(
        mut env: JNIEnv,
        _class: JClass,
        current_json: JString,
        proposed_json: JString,
        is_locked: jboolean,
    ) -> jboolean {
        let c_str: String = env.get_string(&current_json).map(|s| s.into()).unwrap_or_default();
        let p_str: String = env.get_string(&proposed_json).map(|s| s.into()).unwrap_or_default();
        let cur: DetoxPolicy = serde_json::from_str(&c_str).unwrap_or_default();
        let prop: DetoxPolicy = serde_json::from_str(&p_str).unwrap_or_default();
        if is_policy_change_allowed(&cur, &prop, is_locked == JNI_TRUE) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_chester_detox_engine_RustCoreBridge_nativeIsNewerVersion(
        mut env: JNIEnv,
        _class: JClass,
        current_ver: JString,
        latest_ver: JString,
    ) -> jboolean {
        let c: String = env.get_string(&current_ver).map(|s| s.into()).unwrap_or_default();
        let l: String = env.get_string(&latest_ver).map(|s| s.into()).unwrap_or_default();
        if is_newer_version(&c, &l) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_chester_detox_engine_RustCoreBridge_nativeHashPin(
        mut env: JNIEnv,
        _class: JClass,
        pin: JString,
    ) -> jlong {
        let s: String = env.get_string(&pin).map(|v| v.into()).unwrap_or_default();
        hash_pin(&s) as jlong
    }

    #[no_mangle]
    pub extern "system" fn Java_com_chester_detox_engine_RustCoreBridge_nativeDetectClockTamper(
        _env: JNIEnv,
        _class: JClass,
        anchor_wall_ms: jlong,
        anchor_elapsed_ms: jlong,
        now_wall_ms: jlong,
        now_elapsed_ms: jlong,
    ) -> jboolean {
        let tampered = detect_clock_tamper(
            &ClockAnchor {
                wall_ms: anchor_wall_ms,
                elapsed_ms: anchor_elapsed_ms,
            },
            now_wall_ms,
            now_elapsed_ms,
        );
        if tampered {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blocks_instagram_after_daily_limit_but_allows_phone_and_sms() {
        let policy = DetoxPolicy {
            daily_limit_minutes: 120,
            night_lock_enabled: false,
            ..Default::default()
        };

        let under = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 90 * 60,
                current_minute_of_day: 14 * 60,
                now_elapsed_ms: 1000,
                window_text_hint: String::new(),
                clock_tampered: false,
            },
        );
        assert!(under.allow);
        assert!(!under.essential_mode_active);

        let warn = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 102 * 60,
                current_minute_of_day: 14 * 60,
                now_elapsed_ms: 1000,
                window_text_hint: String::new(),
                clock_tampered: false,
            },
        );
        assert!(warn.allow);
        assert!(warn.warn_near_limit);

        let blocked = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 125 * 60,
                current_minute_of_day: 21 * 60,
                now_elapsed_ms: 1000,
                window_text_hint: String::new(),
                clock_tampered: false,
            },
        );
        assert!(!blocked.allow);
        assert!(blocked.essential_mode_active);
        assert_eq!(blocked.reason, BlockReason::DailyLimitReached);

        for essential in [
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.google.android.apps.maps",
            "com.android.incallui",
        ] {
            let res = evaluate_access(
                &policy,
                &AccessRequest {
                    package_name: essential.into(),
                    used_seconds_today: 150 * 60,
                    current_minute_of_day: 21 * 60,
                    now_elapsed_ms: 1000,
                    window_text_hint: String::new(),
                    clock_tampered: false,
                },
            );
            assert!(res.allow, "{essential} must remain allowed!");
        }
    }

    #[test]
    fn focus_session_blocks_distractions_and_expires_cleanly() {
        let policy = DetoxPolicy {
            daily_limit_minutes: 180,
            night_lock_enabled: false,
            focus_lock_until_elapsed_ms: 60_000 + 30 * 60_000,
            ..Default::default()
        };

        let active = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.zhiliaoapp.musically".into(), // TikTok
                used_seconds_today: 10 * 60,
                current_minute_of_day: 11 * 60,
                now_elapsed_ms: 60_000 + 10 * 60_000,
                window_text_hint: String::new(),
                clock_tampered: false,
            },
        );
        assert!(!active.allow);
        assert_eq!(active.reason, BlockReason::FocusSessionActive);
        assert_eq!(active.focus_remaining_minutes, 20);

        let expired = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.zhiliaoapp.musically".into(),
                used_seconds_today: 10 * 60,
                current_minute_of_day: 11 * 60 + 35,
                now_elapsed_ms: 60_000 + 31 * 60_000,
                window_text_hint: String::new(),
                clock_tampered: false,
            },
        );
        assert!(expired.allow);
        assert!(!expired.essential_mode_active);
    }

    #[test]
    fn strict_mode_prevents_weakening_own_rules_while_locked() {
        let current = DetoxPolicy {
            daily_limit_minutes: 120,
            strict_mode: true,
            night_lock_enabled: true,
            ..Default::default()
        };

        // Attempting to raise limit from 2h -> 4h while locked MUST FAIL
        let raise_limit = DetoxPolicy {
            daily_limit_minutes: 240,
            ..current.clone()
        };
        assert!(!is_policy_change_allowed(&current, &raise_limit, true));
        // Allowed when NOT locked
        assert!(is_policy_change_allowed(&current, &raise_limit, false));

        // Attempting to disable strict mode while locked MUST FAIL
        let disable_strict = DetoxPolicy {
            strict_mode: false,
            ..current.clone()
        };
        assert!(!is_policy_change_allowed(&current, &disable_strict, true));

        // Attempting to sneak Instagram into essentials while locked MUST FAIL
        let mut sneak_insta = current.clone();
        sneak_insta
            .essential_packages
            .push("com.instagram.android".into());
        assert!(!is_policy_change_allowed(&current, &sneak_insta, true));

        // Tightening limit (2h -> 1h) IS allowed even while locked
        let tighten = DetoxPolicy {
            daily_limit_minutes: 60,
            ..current.clone()
        };
        assert!(is_policy_change_allowed(&current, &tighten, true));
    }

    #[test]
    fn strict_mode_blocks_force_stop_bypass_in_settings() {
        let policy = DetoxPolicy {
            daily_limit_minutes: 60,
            strict_mode: true,
            night_lock_enabled: false,
            ..Default::default()
        };
        let res = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.android.settings".into(),
                used_seconds_today: 65 * 60,
                current_minute_of_day: 16 * 60,
                now_elapsed_ms: 5000,
                window_text_hint: "Chester Detox — Durmaya zorla".into(),
                clock_tampered: false,
            },
        );
        assert!(!res.allow);
        assert_eq!(res.reason, BlockReason::AntiBypassProtection);
    }

    #[test]
    fn night_lock_wraps_across_midnight() {
        assert!(is_in_night_window(23 * 60 + 45, 23 * 60 + 30, 7 * 60));
        assert!(is_in_night_window(2 * 60, 23 * 60 + 30, 7 * 60));
        assert!(!is_in_night_window(8 * 60, 23 * 60 + 30, 7 * 60));
    }

    #[test]
    fn clock_tamper_detects_rollback() {
        let anchor = ClockAnchor {
            wall_ms: 1_700_000_000_000,
            elapsed_ms: 100_000,
        };
        assert!(detect_clock_tamper(
            &anchor,
            anchor.wall_ms - 2 * 3_600_000,
            anchor.elapsed_ms + 3_600_000
        ));
        assert!(!detect_clock_tamper(
            &anchor,
            anchor.wall_ms + 3_600_000,
            anchor.elapsed_ms + 3_600_000
        ));
    }

    #[test]
    fn semver_update_comparison_works() {
        assert!(is_newer_version("1.0.0", "v1.0.1"));
        assert!(is_newer_version("1.0.9", "1.1.0"));
        assert!(is_newer_version("1.2.0", "v1.10.0"));
        assert!(is_newer_version("0.9.9", "1.0.0"));
        assert!(!is_newer_version("1.0.0", "v1.0.0"));
        assert!(!is_newer_version("1.2.0", "1.1.9"));
    }

    #[test]
    fn pin_hash_roundtrip() {
        let h = hash_pin("2580");
        assert!(verify_pin("2580", h));
        assert!(!verify_pin("1234", h));
    }

    #[test]
    fn json_roundtrip_evaluate_matches_direct() {
        let policy = DetoxPolicy {
            daily_limit_minutes: 60,
            night_lock_enabled: false,
            ..Default::default()
        };
        let req = AccessRequest {
            package_name: "com.instagram.android".into(),
            used_seconds_today: 70 * 60,
            current_minute_of_day: 15 * 60,
            now_elapsed_ms: 12345,
            window_text_hint: String::new(),
            clock_tampered: false,
        };
        let json = evaluate_json(
            &serde_json::to_string(&policy).unwrap(),
            &serde_json::to_string(&req).unwrap(),
        );
        let parsed: AccessDecision = serde_json::from_str(&json).unwrap();
        assert!(!parsed.allow);
        assert_eq!(parsed.reason, BlockReason::DailyLimitReached);
    }
}
