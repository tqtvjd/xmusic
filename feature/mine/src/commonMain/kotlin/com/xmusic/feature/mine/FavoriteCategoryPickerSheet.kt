package com.xmusic.feature.mine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.Track

/**
 * 收藏分组多选底部弹窗：支持将歌曲同时加入或移出多个自定义收藏分组，并支持快捷新建分组。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteCategoryPickerSheet(
    track: Track,
    categories: List<FavoriteCategory>,
    onCreateCategory: (String) -> FavoriteCategory?,
    onApplyCategories: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val initialIds = remember(track.id, track.platform, categories) {
        categories
            .filter { cat -> cat.tracks.any { it.platform == track.platform && it.id == track.id } }
            .map { it.id }
            .toSet()
    }
    var selectedIds by remember(initialIds) { mutableStateOf(initialIds) }
    var newCategoryName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = XMusicSpacing.lg)
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = "收藏到分组",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${track.name} - ${track.artist}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(categories, key = { it.id }) { category ->
                    val checked = category.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .xmusicChoice(checked, RoundedCornerShape(10.dp), MaterialTheme.colorScheme)
                            .clickable {
                                selectedIds = if (checked) {
                                    selectedIds - category.id
                                } else {
                                    selectedIds + category.id
                                }
                            }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedIds = if (isChecked) {
                                    selectedIds + category.id
                                } else {
                                    selectedIds - category.id
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${category.tracks.size} 首",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    singleLine = true,
                    placeholder = { Text("新建分组名称") },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    enabled = newCategoryName.isNotBlank(),
                    onClick = {
                        val created = onCreateCategory(newCategoryName)
                        if (created != null) {
                            selectedIds = selectedIds + created.id
                            newCategoryName = ""
                        }
                    }
                ) {
                    Icon(imageVector = XMusicIcons.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("新建")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onApplyCategories(selectedIds)
                        onDismiss()
                    }
                ) {
                    Text("确定")
                }
            }
        }
    }
}
