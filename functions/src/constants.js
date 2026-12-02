"use strict";

const DEFAULT_REWARDS_CONFIG = Object.freeze({
  // Real-money conversions and withdrawals stay disabled until backend is deployed and audited.
  realMoneyWithdrawalsEnabled: false,
  minWithdrawalCoins: 100000,
  coinsPerInr: 1000,
  dailyAdCap: 10,
  coinsPerRewardedAd: 15,
  adCooldownMillis: 15000,
  noticeMessage:
    "Real-money conversions and withdrawals are disabled until the secure backend is deployed and verified.",
});

const DAILY_CHECKIN_REWARDS = Object.freeze([
  { day: 1, coins: 15, xp: 40 },
  { day: 2, coins: 20, xp: 50 },
  { day: 3, coins: 25, xp: 60 },
  { day: 4, coins: 30, xp: 75 },
  { day: 5, coins: 40, xp: 90 },
  { day: 6, coins: 50, xp: 110 },
  { day: 7, coins: 100, xp: 180 },
]);

const STEP_MILESTONES = Object.freeze({
  steps_5000: { id: "steps_5000", title: "5,000 Steps Milestone", targetSteps: 5000, coins: 20, xp: 60 },
  steps_10000: { id: "steps_10000", title: "10,000 Steps Milestone", targetSteps: 10000, coins: 45, xp: 120 },
  steps_15000: { id: "steps_15000", title: "15,000 Steps Milestone", targetSteps: 15000, coins: 80, xp: 200 },
  steps_25000: { id: "steps_25000", title: "25,000 Steps Milestone", targetSteps: 25000, coins: 150, xp: 350 },
});

const SUBSCRIPTION_PRODUCTS = Object.freeze({
  step_kingdom_pro_monthly: "monthly",
  step_kingdom_pro_yearly: "yearly",
});

const ANTI_CHEAT = Object.freeze({
  MAX_WALKING_SPEED_MPS: 4.5, // ~16.2 km/h upper bound for brisk jog/walk
  MAX_STEP_RATE_PER_SEC: 4.0,
  MAX_SESSION_STEPS: 60000,
  MIN_LOOP_POINTS: 4,
  MIN_TERRITORY_AREA_SQM: 25.0,
  MAX_TERRITORY_AREA_SQM: 5000000.0,
  MAX_LOOP_CLOSURE_DISTANCE_M: 90.0,
  ANDROID_PACKAGE_NAME: "com.aistudio.stepkingdom.rkvmqz",
});

function utcEpochDay(nowMs = Date.now()) {
  return Math.floor(nowMs / 86400000);
}

function levelFromXp(xp) {
  const safeXp = Math.max(0, Number(xp) || 0);
  return Math.min(500, Math.floor(safeXp / 500) + 1);
}

async function getRewardsConfig(db) {
  const snap = await db.collection("appConfig").doc("rewards").get();
  if (!snap.exists) {
    return { ...DEFAULT_REWARDS_CONFIG };
  }
  const data = snap.data() || {};
  return {
    ...DEFAULT_REWARDS_CONFIG,
    ...data,
    realMoneyWithdrawalsEnabled: data.realMoneyWithdrawalsEnabled === true,
  };
}

module.exports = {
  DEFAULT_REWARDS_CONFIG,
  DAILY_CHECKIN_REWARDS,
  STEP_MILESTONES,
  SUBSCRIPTION_PRODUCTS,
  ANTI_CHEAT,
  utcEpochDay,
  levelFromXp,
  getRewardsConfig,
};
