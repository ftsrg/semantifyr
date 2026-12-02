/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.wire;

import java.util.List;

public record SettingsOptions(List<OptimizationLevel> optimizationLevels, List<ArtifactsPreset> artifactPresets) {}
