package com.seekerguard.alerts

import android.content.Context
import com.seekerguard.data.MarketFeed
import com.seekerguard.data.PriceAlertRule
import org.json.JSONArray
import org.json.JSONObject

class AlertStorage(context: Context) {

    private val prefs = context.getSharedPreferences("seekerguard_prefs", Context.MODE_PRIVATE)

    fun loadAlerts(): List<PriceAlertRule> {
        val raw = prefs.getString("alerts_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<PriceAlertRule>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    PriceAlertRule(
                        id = o.optString("id"),
                        mint = o.optString("mint"),
                        symbol = o.optString("symbol"),
                        targetPriceUsd = o.optDouble("targetPriceUsd", 0.0),
                        triggerAbove = o.optBoolean("triggerAbove", true),
                        minReserveFloorUsd = o.optDouble("minReserveFloorUsd", 0.0),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAlerts(alerts: List<PriceAlertRule>) {
        val arr = JSONArray()
        for (a in alerts) {
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("mint", a.mint)
                    put("symbol", a.symbol)
                    put("targetPriceUsd", a.targetPriceUsd)
                    put("triggerAbove", a.triggerAbove)
                    put("minReserveFloorUsd", a.minReserveFloorUsd)
                    put("createdAtMs", a.createdAtMs)
                }
            )
        }
        prefs.edit().putString("alerts_json", arr.toString()).apply()
    }

    fun addAlert(rule: PriceAlertRule): List<PriceAlertRule> {
        val next = loadAlerts().filterNot { it.id == rule.id } + rule
        saveAlerts(next)
        return next
    }

    fun removeAlert(id: String): List<PriceAlertRule> {
        val next = loadAlerts().filterNot { it.id == id }
        saveAlerts(next)
        return next
    }

    fun cacheWidgetTelemetry(feed: MarketFeed) {
        prefs.edit()
            .putFloat("widget_sol_price", feed.solPriceUsd.toFloat())
            .putFloat("widget_sol_chg", feed.solChange24hPct.toFloat())
            .putFloat("widget_skr_price", (feed.skrReference?.priceUsd ?: 0.0).toFloat())
            .putInt("widget_traps_blocked", feed.summary.dangerBlockedCount)
            .putLong("widget_slot", feed.solanaRpcSlot)
            .apply()
    }

    fun readWidgetTelemetry(): WidgetSnapshot {
        return WidgetSnapshot(
            solPriceUsd = prefs.getFloat("widget_sol_price", 60.23f).toDouble(),
            solChange24hPct = prefs.getFloat("widget_sol_chg", 0.0f).toDouble(),
            skrPriceUsd = prefs.getFloat("widget_skr_price", 0.0083f).toDouble(),
            trapsBlocked = prefs.getInt("widget_traps_blocked", 22),
            slot = prefs.getLong("widget_slot", 478622906L),
        )
    }

    data class WidgetSnapshot(
        val solPriceUsd: Double,
        val solChange24hPct: Double,
        val skrPriceUsd: Double,
        val trapsBlocked: Int,
        val slot: Long,
    )
}
