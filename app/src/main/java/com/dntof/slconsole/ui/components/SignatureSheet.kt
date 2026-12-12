// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.data.local.ReleaseApkCheck
import com.dntof.slconsole.data.local.SignatureCheck
import com.dntof.slconsole.security.SecureScreenshotEffect
import androidx.compose.ui.res.stringResource
import com.dntof.slconsole.R

/** 点徽标或「非官方版本」时弹出：当前安装包证书指纹和官方指纹，方便用户自己核对。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureSheet(
    report: SignatureCheck.Report,
    online: ReleaseApkCheck.Status = ReleaseApkCheck.Status.Checking,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val official = report.mismatch == 0
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        SecureScreenshotEffect()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.signature_sheet_signing_certificate), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (official) {
                    stringResource(R.string.signature_sheet_packages_signature_matches_official_certific)
                } else {
                    stringResource(R.string.signature_sheet_packages_signature_doesnt_match_official, SignatureCheck.RELEASES_URL)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (official) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            Fingerprint(stringResource(R.string.signature_sheet_package_packagemanager), SignatureCheck.hex(report.packageManagerHash))
            Fingerprint(stringResource(R.string.signature_sheet_package_apk_signing_block), SignatureCheck.hex(report.apkBlockHash))
            Fingerprint(stringResource(R.string.signature_sheet_official_certificate), SignatureCheck.hex(report.official))
            OnlineApkStatusBlock(online)
            Text(
                stringResource(R.string.signature_sheet_sha_256_official_fingerprint_also),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun OnlineApkStatusLine(status: ReleaseApkCheck.Status) {
    val mismatch = status is ReleaseApkCheck.Status.Mismatch
    Text(
        onlineStatusText(status),
        style = MaterialTheme.typography.bodySmall,
        color = if (mismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun OnlineApkStatusBlock(status: ReleaseApkCheck.Status) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.signature_online_heading),
            style = MaterialTheme.typography.labelLarge,
        )
        OnlineApkStatusLine(status)
        when (status) {
            is ReleaseApkCheck.Status.Match ->
                Fingerprint(stringResource(R.string.signature_online_local_apk), groupedHex(status.sha256))
            is ReleaseApkCheck.Status.Mismatch -> {
                Fingerprint(stringResource(R.string.signature_online_local_apk), groupedHex(status.local))
                Fingerprint(stringResource(R.string.signature_online_github_apk), groupedHex(status.remote))
            }
            else -> Unit
        }
    }
}

@Composable
private fun onlineStatusText(status: ReleaseApkCheck.Status): String = when (status) {
    ReleaseApkCheck.Status.Checking -> stringResource(R.string.signature_online_checking)
    is ReleaseApkCheck.Status.Match -> stringResource(R.string.signature_online_match)
    is ReleaseApkCheck.Status.Mismatch -> stringResource(R.string.signature_online_mismatch)
    ReleaseApkCheck.Status.NotFound -> stringResource(R.string.signature_online_not_found)
    ReleaseApkCheck.Status.Skipped -> stringResource(R.string.signature_online_skipped)
}

private fun groupedHex(hex: String): String {
    val clean = hex.filter { it != ':' }.uppercase()
    if (clean.length != 64) return hex
    return clean.chunked(2).joinToString(":")
}

@Composable
private fun Fingerprint(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        // 32 字节分两行，每行 16 个，免得一个字节被折到下一行
        val parts = value.split(":")
        val shown = if (parts.size == 32) {
            parts.take(16).joinToString(":") + "\n" + parts.drop(16).joinToString(":")
        } else {
            value
        }
        SelectionContainer {
            Text(
                shown,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
