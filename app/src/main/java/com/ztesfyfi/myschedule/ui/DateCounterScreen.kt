package com.ztesfyfi.myschedule.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ztesfyfi.myschedule.counter.DateCount
import com.ztesfyfi.myschedule.counter.DateCounter
import com.ztesfyfi.myschedule.counter.LunarDate
import com.ztesfyfi.myschedule.counter.LunarHistoryCodec
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DateCounterScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var history by remember { mutableStateOf<List<com.ztesfyfi.myschedule.counter.LunarMonth>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var mode by rememberSaveable { mutableStateOf("solar") }
    var solarStart by rememberSaveable { mutableStateOf("2000-01-01") }
    var lunarYear by rememberSaveable { mutableStateOf("2000") }
    var lunarMonth by rememberSaveable { mutableStateOf("8") }
    var lunarDay by rememberSaveable { mutableStateOf("1") }
    var leapMonth by rememberSaveable { mutableStateOf(false) }
    var result by remember { mutableStateOf<DateCount?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()

    LaunchedEffect(Unit) {
        loading = true
        history = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("lunar_months.txt").bufferedReader(Charsets.UTF_8).use {
                    LunarHistoryCodec.decode(it.readText())
                }
            }.getOrDefault(emptyMap())
        }
        loading = false
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("计算起始日期到今天的时间跨度", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { mode = "solar"; result = null; error = null }) {
                Text("公历", color = if (mode == "solar") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (mode == "solar") FontWeight.Bold else FontWeight.Normal)
            }
            TextButton(onClick = { mode = "lunar"; result = null; error = null }) {
                Text("农历", color = if (mode == "lunar") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (mode == "lunar") FontWeight.Bold else FontWeight.Normal)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mode == "solar") {
                    Text("公历起始日期", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = solarStart,
                        onValueChange = { solarStart = it; result = null; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("年-月-日") },
                        placeholder = { Text("2000-01-01") },
                        singleLine = true
                    )
                } else {
                    Text("农历起始日期", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(lunarYear, { lunarYear = it.filter(Char::isDigit); result = null; error = null },
                            modifier = Modifier.weight(1.2f), label = { Text("农历年") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(lunarMonth, { lunarMonth = it.filter(Char::isDigit); result = null; error = null },
                            modifier = Modifier.weight(0.8f), label = { Text("月") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(lunarDay, { lunarDay = it.filter(Char::isDigit); result = null; error = null },
                            modifier = Modifier.weight(0.8f), label = { Text("日") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = leapMonth, onCheckedChange = { leapMonth = it; result = null })
                        Text("闰月")
                    }
                    Text("示例：农历2000年八月初一；闰月请勾选“闰月”。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = {
                        error = null
                        result = null
                        runCatching {
                            if (mode == "solar") {
                                DateCounter.countSolar(LocalDate.parse(solarStart.trim()), today)
                            } else {
                                val start = LunarDate(lunarYear.toInt(), lunarMonth.toInt(), lunarDay.toInt(), leapMonth)
                                val todayLunar = requireNotNull(LunarHistoryCodec.toLunarDate(today, history)) { "历史数据中没有今天的农历日期" }
                                DateCounter.countLunar(start, todayLunar, history)
                            }
                        }.onSuccess { result = it }.onFailure { error = it.message ?: "日期无效" }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading && (mode == "solar" || history.isNotEmpty())
                ) { Text("计算距离今天") }
            }
        }

        if (loading) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
            }
        } else if (mode == "lunar" && history.isEmpty()) {
            Text("农历月份数据尚未生成，请更新应用或重新构建。", color = MaterialTheme.colorScheme.error)
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        result?.let { count ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (count.isFuture) "距离目标日期" else "距离今天", style = MaterialTheme.typography.titleMedium)
                    Text("${if (count.isFuture) "还有" else "已经"} ${count.totalDays} 天",
                        style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("${count.years} 年 ${count.months} 个月 ${count.days} 天",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(if (mode == "solar") "按公历年月日计算" else "按农历月份顺序计算（ChineseZodiac.com 数据，香港天文台校验）",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
