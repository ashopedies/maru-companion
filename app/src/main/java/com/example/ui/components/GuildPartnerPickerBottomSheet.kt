package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GuildMemberOwner
import com.example.data.ResolvedGuildMember
import com.example.ui.theme.maruColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuildPartnerPickerBottomSheet(
    candidateMembers: List<ResolvedGuildMember>,
    pairedMember: ResolvedGuildMember?,
    onDismiss: () -> Unit,
    onSelectPartner: (partnerSlug: String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var partnerSearchQuery by remember { mutableStateOf("") }

    val sortedCandidates = remember(candidateMembers) {
        candidateMembers.sortedWith(
            compareByDescending<ResolvedGuildMember> { it.owner == GuildMemberOwner.FRIEND }
                .thenByDescending { it.member.level }
                .thenBy { it.member.name.lowercase(Locale.ROOT) }
        )
    }
    val filteredCandidates = remember(sortedCandidates, partnerSearchQuery) {
        val q = partnerSearchQuery.trim()
        if (q.isBlank()) sortedCandidates
        else sortedCandidates.filter {
            it.member.name.contains(q, ignoreCase = true) ||
                it.compactSpecAndRoleLine.contains(q, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Choose a guildmate to play with",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("guild_pair_picker_title")
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close guildmate picker")
                }
            }

            OutlinedTextField(
                value = partnerSearchQuery,
                onValueChange = { partnerSearchQuery = it },
                placeholder = { Text("Search guildmates…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (partnerSearchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { partnerSearchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear partner search")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guild_pair_search_input")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .testTag("guild_pair_picker_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredCandidates, key = { it.memberKey }) { candidate ->
                    val isSelected = pairedMember?.memberKey == candidate.memberKey
                    val ownerSuffix = candidate.owner?.let { " · ${it.label}" }.orEmpty()
                    Surface(
                        onClick = {
                            onSelectPartner(if (isSelected) null else candidate.member.normalizedSlug)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("guild_pair_option_${candidate.member.normalizedSlug}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${candidate.member.name} (${candidate.member.displayLevel}$ownerSuffix)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = candidate.compactSpecAndRoleLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected partner",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (filteredCandidates.isEmpty()) {
                    item(key = "guild_pair_search_empty") {
                        Text(
                            text = "No guildmates match \"$partnerSearchQuery\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }

            if (pairedMember != null) {
                OutlinedButton(
                    onClick = {
                        onSelectPartner(null)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("guild_pair_clear_btn")
                ) {
                    Text("Clear partner")
                }
            }
        }
    }
}
