/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import kotlinx.datetime.LocalDate

/** The day as the user's language and region write a date (on the iPhone, medium style). */
expect fun formatDay(day: LocalDate): String
