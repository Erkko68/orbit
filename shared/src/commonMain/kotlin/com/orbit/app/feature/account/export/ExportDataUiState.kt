package com.orbit.app.feature.account.export

import com.orbit.app.domain.repository.ExportCategory

data class ExportDataUiState(
    val selected: Set<ExportCategory> = ExportCategory.entries.toSet(),
    val exporting: Boolean = false,
    val failed: Boolean = false,
    val shared: Boolean = false,
) {
    val canExport: Boolean get() = selected.isNotEmpty() && !exporting
}
