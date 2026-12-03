package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.RuleItem
import com.charlotte.luke.nativeapp.logic.ABOUT_PAGE
import com.charlotte.luke.nativeapp.logic.InfoBlock
import com.charlotte.luke.nativeapp.logic.InfoPage
import com.charlotte.luke.nativeapp.logic.PRIVACY_PAGE
import com.charlotte.luke.nativeapp.logic.TERMS_PAGE
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * About / Rules / Privacy / Terms (about.html, rules.html,
 * privacy.html, terms.html). About, Privacy and Terms are static
 * text, rendered natively in the site's own wording. Rules &
 * boundaries is the live shared list from /api/rules: two sections —
 * rules (things we both agree to do) and boundaries (things we need
 * to feel safe and respected) — add one, and delete only your own
 * (or one with no saved author), exactly like the site.
 */
@Composable
fun InfoScreen(
    repository: CharlotteRepository,
    user: String,
    page: String,
    onNavigate: (String) -> Unit = {},
) {
    when (page) {
        "rules" -> RulesScreen(repository, user)
        "about" -> StaticInfoScreen(page = ABOUT_PAGE, onNavigate = onNavigate)
        "privacy" -> StaticInfoScreen(page = PRIVACY_PAGE, onNavigate = onNavigate)
        "terms" -> StaticInfoScreen(page = TERMS_PAGE, onNavigate = onNavigate)
        else -> StaticInfoScreen(page = ABOUT_PAGE, onNavigate = onNavigate)
    }
}

@Composable
private fun StaticInfoScreen(page: InfoPage, onNavigate: (String) -> Unit = {}) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(page.eyebrow, color = SiteSectionGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(page.title, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 30.sp, color = SiteNavyHeading, lineHeight = 36.sp)
            if (page.effective.isNotBlank()) Text(page.effective, color = SiteMuted, fontSize = 13.sp)
        }
        page.blocks.forEach { block ->
            when (block) {
                is InfoBlock.Heading -> item {
                    Text(block.text, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                }
                is InfoBlock.Paragraph -> item {
                    Text(block.text, color = SiteNavyHeading, fontSize = 15.sp, lineHeight = 24.sp)
                }
                is InfoBlock.Callout -> item {
                    SiteCard {
                        SiteCardInner {
                            Text(block.text, color = SiteNavyHeading, fontSize = 15.sp, lineHeight = 23.sp)
                        }
                    }
                }
                is InfoBlock.Bullets -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        block.items.forEach { bullet ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("•", color = SiteNavyHeading)
                                Text(bullet, color = SiteNavyHeading, fontSize = 15.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        if (page == ABOUT_PAGE) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onNavigate("privacy") },
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        shape = RoundedCornerShape(999.dp),
                    ) { Text("Privacy Policy") }
                    Button(
                        onClick = { onNavigate("terms") },
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        shape = RoundedCornerShape(999.dp),
                    ) { Text("Terms of Service") }
                }
            }
        }
        if (page == PRIVACY_PAGE) {
            item {
                TextButton(onClick = { onNavigate("terms") }) { Text("Terms of Service", color = SiteBlue) }
            }
        }
        if (page == TERMS_PAGE) {
            item {
                TextButton(onClick = { onNavigate("privacy") }) { Text("Privacy Policy", color = SiteBlue) }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun RulesScreen(repository: CharlotteRepository, user: String) {
    var rules by remember { mutableStateOf<List<RuleItem>>(emptyList()) }
    var boundaries by remember { mutableStateOf<List<RuleItem>>(emptyList()) }
    var sha by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var ruleDraft by remember { mutableStateOf("") }
    var boundaryDraft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.rules()
                .onSuccess { res -> rules = res.rules; boundaries = res.boundaries; sha = res.sha }
                .onFailure { status = it.message }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Rules & boundaries", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 30.sp, color = SiteNavyHeading, lineHeight = 36.sp)
            Text("What we agree on and what we need", color = SiteMuted, fontSize = 15.sp)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        }
        item {
            RulesSection(
                title = "🤍 Our rules",
                hint = "Things we both agree to do.",
                items = rules,
                draft = ruleDraft,
                onDraftChange = { ruleDraft = it },
                placeholder = "e.g. Always tell each other if something is wrong",
                emptyText = "No rules yet — add the first one.",
                user = user,
                onAdd = {
                    if (ruleDraft.isBlank()) return@RulesSection
                    scope.launch {
                        repository.addRule(user, "rules", ruleDraft.trim(), sha)
                            .onSuccess { res -> rules = res.rules; boundaries = res.boundaries; sha = res.sha; ruleDraft = "" }
                            .onFailure { status = it.message }
                    }
                },
                onDelete = { item ->
                    scope.launch {
                        repository.deleteRule(user, "rules", item.id, sha)
                            .onSuccess { res -> rules = res.rules; boundaries = res.boundaries; sha = res.sha }
                            .onFailure { status = it.message }
                    }
                },
            )
        }
        item {
            RulesSection(
                title = "🛑 Our boundaries",
                hint = "Things we need to feel safe and respected.",
                items = boundaries,
                draft = boundaryDraft,
                onDraftChange = { boundaryDraft = it },
                placeholder = "e.g. No going quiet for a whole day without saying why",
                emptyText = "No boundaries yet — add the first one.",
                user = user,
                onAdd = {
                    if (boundaryDraft.isBlank()) return@RulesSection
                    scope.launch {
                        repository.addRule(user, "boundaries", boundaryDraft.trim(), sha)
                            .onSuccess { res -> rules = res.rules; boundaries = res.boundaries; sha = res.sha; boundaryDraft = "" }
                            .onFailure { status = it.message }
                    }
                },
                onDelete = { item ->
                    scope.launch {
                        repository.deleteRule(user, "boundaries", item.id, sha)
                            .onSuccess { res -> rules = res.rules; boundaries = res.boundaries; sha = res.sha }
                            .onFailure { status = it.message }
                    }
                },
            )
        }
        status?.let { item { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) } }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun RulesSection(
    title: String,
    hint: String,
    items: List<RuleItem>,
    draft: String,
    onDraftChange: (String) -> Unit,
    placeholder: String,
    emptyText: String,
    user: String,
    onAdd: () -> Unit,
    onDelete: (RuleItem) -> Unit,
) {
    SiteCard {
        SiteCardInner {
            Text(title, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
            Text(hint, color = SiteMuted, fontSize = 14.sp)
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                label = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onAdd,
                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                shape = RoundedCornerShape(999.dp),
            ) { Text("Add ${if (title.contains("boundaries", ignoreCase = true)) "boundary" else "rule"}") }
            if (items.isEmpty()) {
                Text(emptyText, color = SiteMuted, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            } else {
                items.forEach { item ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(item.text, color = SiteNavyHeading, fontSize = 15.sp, lineHeight = 22.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "By ${item.author.ifBlank { "Unknown" }} • ${item.date}",
                                color = SiteMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            if (item.canDelete(user)) {
                                TextButton(onClick = { onDelete(item) }) { Text("Delete", color = SiteMuted) }
                            }
                        }
                    }
                }
            }
        }
    }
}
