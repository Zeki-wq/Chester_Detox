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

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ReductionPlan {
    pub enabled: bool,
    pub start_minutes: u32,
    pub target_minutes: u32,
    pub duration_days: u32,
    pub start_epoch_day: i64,
}

impl Default for ReductionPlan {
    fn default() -> Self {
        Self {
            enabled: false,
            start_minutes: 300,
            target_minutes: 120,
            duration_days: 14,
            start_epoch_day: 0,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct FocusSchedule {
    pub id: String,
    pub name: String,
    pub enabled: bool,
    /// Bitmask of active weekdays: bit 0 = Mon .. bit 6 = Sun (0b0011111 = weekdays, 0b1111111 = every day).
    pub days_mask: u8,
    pub start_minute: u16,
    pub end_minute: u16,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PomodoroSession {
    pub active: bool,
    pub focus_minutes: u32,
    pub break_minutes: u32,
    pub total_cycles: u32,
    pub started_elapsed_ms: i64,
}

impl Default for PomodoroSession {
    fn default() -> Self {
        Self {
            active: false,
            focus_minutes: 50,
            break_minutes: 10,
            total_cycles: 4,
            started_elapsed_ms: 0,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DetoxPolicy {
    pub daily_limit_minutes: u32,
    #[serde(default)]
    pub reduction_plan: ReductionPlan,
    pub essential_packages: Vec<String>,
    pub system_essential_packages: Vec<String>,
    pub strict_mode: bool,
    pub night_lock_enabled: bool,
    pub night_start_minute: u16,
    pub night_end_minute: u16,
    pub manual_essential_lock: bool,
    #[serde(default)]
    pub focus_lock_until_elapsed_ms: i64,
    #[serde(default)]
    pub pomodoro: PomodoroSession,
    #[serde(default)]
    pub schedules: Vec<FocusSchedule>,
    #[serde(default)]
    pub friction_enabled: bool,
    #[serde(default = "default_friction_seconds")]
    pub friction_seconds: u16,
    #[serde(default)]
    pub friction_packages: Vec<String>,
    pub pin_hash: Option<u64>,
}

fn default_friction_seconds() -> u16 {
    7
}

impl Default for DetoxPolicy {
    fn default() -> Self {
        Self {
            daily_limit_minutes: 120,
            reduction_plan: ReductionPlan::default(),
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
            night_lock_enabled: false,
            night_start_minute: 23 * 60 + 30,
            night_end_minute: 7 * 60,
            manual_essential_lock: false,
            focus_lock_until_elapsed_ms: 0,
            pomodoro: PomodoroSession::default(),
            schedules: Vec::new(),
            friction_enabled: true,
            friction_seconds: 7,
            friction_packages: vec![
                "com.instagram.android".into(),
                "com.zhiliaoapp.musically".into(),
                "com.ss.android.ugc.trill".into(),
                "com.google.android.youtube".into(),
                "com.twitter.android".into(),
                "com.reddit.frontpage".into(),
            ],
            pin_hash: None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AccessRequest {
    pub package_name: String,
    pub used_seconds_today: u64,
    pub current_minute_of_day: u16,
    /// 0 = Monday .. 6 = Sunday
    #[serde(default)]
    pub day_of_week_zero_mon: u8,
    #[serde(default)]
    pub current_epoch_day: i64,
    #[serde(default)]
    pub now_elapsed_ms: i64,
    /// True if user recently passed the breathing/delay screen for this package.
    #[serde(default)]
    pub friction_grace_active: bool,
    pub clock_tampered: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum BlockReason {
    None,
    DailyLimitReached,
    FocusSessionActive,
    PomodoroFocusActive,
    ScheduledFocusActive,
    NightLockActive,
    ManualEssentialMode,
    ClockTamperLock,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum AlertTier {
    None,
    TenMinutesLeft,
    TwoMinutesLeft,
    LimitReached,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AccessDecision {
    pub allow: bool,
    pub essential_mode_active: bool,
    pub require_friction: bool,
    pub friction_seconds: u16,
    pub alert_tier: AlertTier,
    pub remaining_seconds: u64,
    pub effective_limit_minutes: u32,
    pub plan_day: u32,
    pub plan_total_days: u32,
    pub minutes_until_unlock: u32,
    pub focus_remaining_seconds: u64,
    pub pomodoro_in_break: bool,
    pub pomodoro_cycle: u32,
    pub reason: BlockReason,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClockAnchor {
    pub wall_ms: i64,
    pub elapsed_ms: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PomodoroPhase {
    Inactive,
    Focus { remaining_secs: u64, cycle: u32 },
    Break { remaining_secs: u64, cycle: u32 },
}

pub fn evaluate_pomodoro(pomo: &PomodoroSession, now_elapsed_ms: i64) -> PomodoroPhase {
    if !pomo.active || pomo.started_elapsed_ms <= 0 || now_elapsed_ms < pomo.started_elapsed_ms {
        return PomodoroPhase::Inactive;
    }
    let focus_secs = (pomo.focus_minutes.max(1) as u64) * 60;
    let break_secs = (pomo.break_minutes.max(1) as u64) * 60;
    let cycle_secs = focus_secs + break_secs;
    let total_cycles = pomo.total_cycles.max(1) as u64;

    let elapsed_secs = ((now_elapsed_ms - pomo.started_elapsed_ms) / 1000) as u64;
    let cycle_idx = elapsed_secs / cycle_secs;
    if cycle_idx >= total_cycles {
        return PomodoroPhase::Inactive;
    }
    let offset = elapsed_secs % cycle_secs;
    let cycle_num = (cycle_idx + 1) as u32;
    if offset < focus_secs {
        PomodoroPhase::Focus {
            remaining_secs: focus_secs - offset,
            cycle: cycle_num,
        }
    } else {
        // Last cycle finishes right after focus if no trailing break is needed, or runs break cleanly
        PomodoroPhase::Break {
            remaining_secs: cycle_secs - offset,
            cycle: cycle_num,
        }
    }
}

/// Computes today's effective daily screen-time limit in minutes, plus (plan_day, plan_total_days).
pub fn compute_effective_limit(policy: &DetoxPolicy, current_epoch_day: i64) -> (u32, u32, u32) {
    let plan = &policy.reduction_plan;
    if !plan.enabled {
        return (policy.daily_limit_minutes.max(15), 0, 0);
    }

    let total_days = plan.duration_days.max(1);
    let target = plan.target_minutes.max(15);
    let start = plan.start_minutes.max(target);

    if current_epoch_day <= 0 || plan.start_epoch_day <= 0 {
        return (start, 1, total_days);
    }

    let elapsed_days = current_epoch_day.saturating_sub(plan.start_epoch_day).max(0) as u32;
    if elapsed_days >= total_days || total_days <= 1 {
        return (target, total_days, total_days);
    }

    let span = start.saturating_sub(target);
    let denom = total_days.saturating_sub(1).max(1);
    let drop = (span.saturating_mul(elapsed_days)) / denom;
    let today_limit = start.saturating_sub(drop).max(target);
    let day_num = (elapsed_days + 1).min(total_days);
    (today_limit, day_num, total_days)
}

fn active_schedule_remaining_minutes(
    schedules: &[FocusSchedule],
    day_of_week_zero_mon: u8,
    now_min: u16,
) -> Option<u32> {
    let day_bit = 1u8 << (day_of_week_zero_mon % 7);
    for sched in schedules {
        if !sched.enabled {
            continue;
        }
        if (sched.days_mask & day_bit) == 0 {
            continue;
        }
        if is_in_time_window(now_min, sched.start_minute, sched.end_minute) {
            return Some(minutes_until_minute(now_min, sched.end_minute));
        }
    }
    None
}

pub fn evaluate_access(policy: &DetoxPolicy, req: &AccessRequest) -> AccessDecision {
    let (effective_limit_minutes, plan_day, plan_total_days) =
        compute_effective_limit(policy, req.current_epoch_day);

    let limit_secs = (effective_limit_minutes.max(1) as u64) * 60;
    let remaining_seconds = limit_secs.saturating_sub(req.used_seconds_today);
    let daily_exceeded = req.used_seconds_today >= limit_secs;

    let alert_tier = if daily_exceeded {
        AlertTier::LimitReached
    } else if remaining_seconds <= 120 {
        AlertTier::TwoMinutesLeft
    } else if remaining_seconds <= 600 {
        AlertTier::TenMinutesLeft
    } else {
        AlertTier::None
    };

    let focus_remaining_secs_direct = if policy.focus_lock_until_elapsed_ms > 0
        && req.now_elapsed_ms < policy.focus_lock_until_elapsed_ms
    {
        ((policy.focus_lock_until_elapsed_ms - req.now_elapsed_ms) / 1000).max(1) as u64
    } else {
        0
    };
    let focus_active = focus_remaining_secs_direct > 0;

    let pomo_phase = evaluate_pomodoro(&policy.pomodoro, req.now_elapsed_ms);
    let (pomo_focus_active, pomo_in_break, pomo_cycle, pomo_rem_secs) = match pomo_phase {
        PomodoroPhase::Focus { remaining_secs, cycle } => (true, false, cycle, remaining_secs),
        PomodoroPhase::Break { remaining_secs, cycle } => (false, true, cycle, remaining_secs),
        PomodoroPhase::Inactive => (false, false, 0, 0),
    };

    let focus_remaining_seconds = if focus_active {
        focus_remaining_secs_direct
    } else {
        pomo_rem_secs
    };

    let sched_remaining_mins = active_schedule_remaining_minutes(
        &policy.schedules,
        req.day_of_week_zero_mon,
        req.current_minute_of_day,
    );
    let schedule_active = sched_remaining_mins.is_some();

    let night_active = policy.night_lock_enabled
        && is_in_time_window(
            req.current_minute_of_day,
            policy.night_start_minute,
            policy.night_end_minute,
        );

    let essential_mode_active = daily_exceeded
        || focus_active
        || pomo_focus_active
        || schedule_active
        || night_active
        || policy.manual_essential_lock
        || req.clock_tampered;

    let minutes_until_unlock = if focus_active && !daily_exceeded {
        ((focus_remaining_secs_direct + 59) / 60) as u32
    } else if pomo_focus_active && !daily_exceeded {
        ((pomo_rem_secs + 59) / 60) as u32
    } else if let Some(s_mins) = sched_remaining_mins {
        if !daily_exceeded {
            s_mins
        } else {
            1440u32.saturating_sub(req.current_minute_of_day as u32)
        }
    } else if night_active && !daily_exceeded {
        minutes_until_minute(req.current_minute_of_day, policy.night_end_minute)
    } else {
        1440u32.saturating_sub(req.current_minute_of_day as u32)
    };

    let pkg = req.package_name.trim();

    // 1. Safety-critical system packages
    if pkg.is_empty() || is_always_safe(pkg) {
        return AccessDecision {
            allow: true,
            essential_mode_active,
            require_friction: false,
            friction_seconds: 0,
            alert_tier,
            remaining_seconds,
            effective_limit_minutes,
            plan_day,
            plan_total_days,
            minutes_until_unlock,
            focus_remaining_seconds,
            pomodoro_in_break: pomo_in_break,
            pomodoro_cycle: pomo_cycle,
            reason: BlockReason::None,
        };
    }

    // 2. Under daily limit & no Focus/Pomodoro/Schedule/Night lock: ANY app is freely allowed,
    //    except optional mindful launch delay ("Açılış Freni") if enabled for this app.
    if !essential_mode_active {
        let needs_friction = policy.friction_enabled
            && !req.friction_grace_active
            && !is_essential_package(policy, pkg)
            && policy
                .friction_packages
                .iter()
                .any(|p| p.eq_ignore_ascii_case(pkg));

        return AccessDecision {
            allow: true,
            essential_mode_active: false,
            require_friction: needs_friction,
            friction_seconds: if needs_friction {
                policy.friction_seconds.clamp(3, 30)
            } else {
                0
            },
            alert_tier,
            remaining_seconds,
            effective_limit_minutes,
            plan_day,
            plan_total_days,
            minutes_until_unlock: 0,
            focus_remaining_seconds,
            pomodoro_in_break: pomo_in_break,
            pomodoro_cycle: pomo_cycle,
            reason: BlockReason::None,
        };
    }

    // 3. Locked -> allow ONLY whitelisted essential apps!
    if is_essential_package(policy, pkg) {
        return AccessDecision {
            allow: true,
            essential_mode_active: true,
            require_friction: false,
            friction_seconds: 0,
            alert_tier,
            remaining_seconds,
            effective_limit_minutes,
            plan_day,
            plan_total_days,
            minutes_until_unlock,
            focus_remaining_seconds,
            pomodoro_in_break: pomo_in_break,
            pomodoro_cycle: pomo_cycle,
            reason: BlockReason::None,
        };
    }

    // 4. Block non-essential apps
    let reason = if req.clock_tampered {
        BlockReason::ClockTamperLock
    } else if focus_active {
        BlockReason::FocusSessionActive
    } else if pomo_focus_active {
        BlockReason::PomodoroFocusActive
    } else if daily_exceeded {
        BlockReason::DailyLimitReached
    } else if schedule_active {
        BlockReason::ScheduledFocusActive
    } else if policy.manual_essential_lock {
        BlockReason::ManualEssentialMode
    } else {
        BlockReason::NightLockActive
    };

    AccessDecision {
        allow: false,
        essential_mode_active: true,
        require_friction: false,
        friction_seconds: 0,
        alert_tier,
        remaining_seconds: 0,
        effective_limit_minutes,
        plan_day,
        plan_total_days,
        minutes_until_unlock,
        focus_remaining_seconds,
        pomodoro_in_break: pomo_in_break,
        pomodoro_cycle: pomo_cycle,
        reason,
    }
}

pub fn is_policy_change_allowed(
    current: &DetoxPolicy,
    proposed: &DetoxPolicy,
    is_currently_locked: bool,
    current_epoch_day: i64,
) -> bool {
    if !is_currently_locked || !current.strict_mode {
        return true;
    }
    let (cur_eff, _, _) = compute_effective_limit(current, current_epoch_day);
    let (prop_eff, _, _) = compute_effective_limit(proposed, current_epoch_day);
    if prop_eff > cur_eff {
        return false;
    }
    if proposed.daily_limit_minutes > current.daily_limit_minutes {
        return false;
    }
    if current.reduction_plan.enabled && proposed.reduction_plan.enabled {
        if proposed.reduction_plan.target_minutes > current.reduction_plan.target_minutes {
            return false;
        }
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

/// Computes consecutive days (from most recent tracked day backwards) where usage stayed <= limit.
pub fn compute_streak(history_oldest_to_newest: &[(u32, u32)]) -> u32 {
    let mut streak = 0u32;
    for &(used, limit) in history_oldest_to_newest.iter().rev() {
        if used == 0 {
            if streak == 0 {
                continue; // Today hasn't recorded yet; check previous days
            } else {
                break;
            }
        }
        if used <= limit {
            streak += 1;
        } else {
            break;
        }
    }
    streak
}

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

pub fn is_in_time_window(now: u16, start: u16, end: u16) -> bool {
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

pub fn detect_clock_tamper(anchor: &ClockAnchor, now_wall_ms: i64, now_elapsed_ms: i64) -> bool {
    if now_elapsed_ms < anchor.elapsed_ms {
        return false;
    }
    let elapsed_delta = now_elapsed_ms - anchor.elapsed_ms;
    let expected_wall = anchor.wall_ms.saturating_add(elapsed_delta);
    let drift_ms = expected_wall - now_wall_ms;
    drift_ms > 10 * 60 * 1000
}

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
                require_friction: false,
                friction_seconds: 0,
                alert_tier: AlertTier::None,
                remaining_seconds: 0,
                effective_limit_minutes: policy.daily_limit_minutes,
                plan_day: 0,
                plan_total_days: 0,
                minutes_until_unlock: 0,
                focus_remaining_seconds: 0,
                pomodoro_in_break: false,
                pomodoro_cycle: 0,
                reason: BlockReason::None,
            })
            .unwrap_or_default();
        }
    };
    let decision = evaluate_access(&policy, &req);
    serde_json::to_string(&decision).unwrap_or_default()
}

// --- Android JNI Bridge ---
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
        current_epoch_day: jlong,
    ) -> jboolean {
        let c_str: String = env.get_string(&current_json).map(|s| s.into()).unwrap_or_default();
        let p_str: String = env.get_string(&proposed_json).map(|s| s.into()).unwrap_or_default();
        let cur: DetoxPolicy = serde_json::from_str(&c_str).unwrap_or_default();
        let prop: DetoxPolicy = serde_json::from_str(&p_str).unwrap_or_default();
        if is_policy_change_allowed(&cur, &prop, is_locked == JNI_TRUE, current_epoch_day as i64) {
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
    fn reduction_plan_steps_down_and_allows_any_app_within_budget() {
        let day0 = 20_000i64;
        let policy = DetoxPolicy {
            daily_limit_minutes: 120,
            reduction_plan: ReductionPlan {
                enabled: true,
                start_minutes: 300,
                target_minutes: 120,
                duration_days: 7,
                start_epoch_day: day0,
            },
            friction_enabled: false,
            ..Default::default()
        };

        // Day 1: 300 min budget -> Instagram allowed at 250 min
        let d1 = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 250 * 60,
                current_minute_of_day: 16 * 60,
                day_of_week_zero_mon: 0,
                current_epoch_day: day0,
                now_elapsed_ms: 1000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(d1.allow);
        assert_eq!(d1.effective_limit_minutes, 300);

        // Day 4: 210 min budget -> blocked at 212 min, phone still allowed!
        let d4_block = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 212 * 60,
                current_minute_of_day: 16 * 60,
                day_of_week_zero_mon: 3,
                current_epoch_day: day0 + 3,
                now_elapsed_ms: 1000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(!d4_block.allow);
        assert_eq!(d4_block.reason, BlockReason::DailyLimitReached);
        assert_eq!(d4_block.effective_limit_minutes, 210);
        assert_eq!(d4_block.plan_day, 4);
    }

    #[test]
    fn pomodoro_cycles_between_focus_and_break() {
        let start = 100_000i64;
        let policy = DetoxPolicy {
            daily_limit_minutes: 300,
            friction_enabled: false,
            pomodoro: PomodoroSession {
                active: true,
                focus_minutes: 50,
                break_minutes: 10,
                total_cycles: 4,
                started_elapsed_ms: start,
            },
            ..Default::default()
        };

        // At 20 min: in Focus phase -> blocked
        let in_focus = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 10 * 60,
                current_minute_of_day: 10 * 60,
                day_of_week_zero_mon: 1,
                current_epoch_day: 20_000,
                now_elapsed_ms: start + 20 * 60_000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(!in_focus.allow);
        assert_eq!(in_focus.reason, BlockReason::PomodoroFocusActive);
        assert_eq!(in_focus.pomodoro_cycle, 1);

        // At 55 min: in 10-min Break phase -> allowed!
        let in_break = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 10 * 60,
                current_minute_of_day: 10 * 60 + 55,
                day_of_week_zero_mon: 1,
                current_epoch_day: 20_000,
                now_elapsed_ms: start + 55 * 60_000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(in_break.allow);
        assert!(in_break.pomodoro_in_break);
        assert_eq!(in_break.pomodoro_cycle, 1);
    }

    #[test]
    fn scheduled_focus_and_launch_friction_and_alert_tiers() {
        let policy = DetoxPolicy {
            daily_limit_minutes: 120,
            friction_enabled: true,
            friction_seconds: 8,
            schedules: vec![FocusSchedule {
                id: "work".into(),
                name: "Ders / İş".into(),
                enabled: true,
                days_mask: 0b0011111, // Mon..Fri
                start_minute: 9 * 60,
                end_minute: 12 * 60,
            }],
            ..Default::default()
        };

        // Monday 10:00 -> Scheduled focus blocks Instagram!
        let mon = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 5 * 60,
                current_minute_of_day: 10 * 60,
                day_of_week_zero_mon: 0,
                current_epoch_day: 20_000,
                now_elapsed_ms: 1000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(!mon.allow);
        assert_eq!(mon.reason, BlockReason::ScheduledFocusActive);

        // Saturday 10:00 (not in weekdays) with 111 mins used -> allowed with 10-min alert + launch friction!
        let sat = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 111 * 60,
                current_minute_of_day: 10 * 60,
                day_of_week_zero_mon: 5,
                current_epoch_day: 20_005,
                now_elapsed_ms: 1000,
                friction_grace_active: false,
                clock_tampered: false,
            },
        );
        assert!(sat.allow);
        assert!(sat.require_friction);
        assert_eq!(sat.friction_seconds, 8);
        assert_eq!(sat.alert_tier, AlertTier::TenMinutesLeft);

        // With 119 mins used -> 2-minute alert tier!
        let two_min = evaluate_access(
            &policy,
            &AccessRequest {
                package_name: "com.instagram.android".into(),
                used_seconds_today: 119 * 60,
                current_minute_of_day: 10 * 60,
                day_of_week_zero_mon: 5,
                current_epoch_day: 20_005,
                now_elapsed_ms: 1000,
                friction_grace_active: true,
                clock_tampered: false,
            },
        );
        assert!(two_min.allow);
        assert!(!two_min.require_friction);
        assert_eq!(two_min.alert_tier, AlertTier::TwoMinutesLeft);
    }

    #[test]
    fn streak_counts_consecutive_under_limit_days() {
        assert_eq!(compute_streak(&[(150, 120), (110, 120), (95, 120), (120, 120)]), 3);
        assert_eq!(compute_streak(&[(90, 120), (80, 120), (0, 120)]), 2);
        assert_eq!(compute_streak(&[(90, 120), (140, 120)]), 0);
    }
}
