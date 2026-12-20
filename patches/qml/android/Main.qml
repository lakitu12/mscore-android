/*
 * SPDX-License-Identifier: GPL-3.0-only
 * MuseScore-Studio-CLA-applies
 *
 * MuseScore Studio
 * Music Composition & Notation
 *
 * Copyright (C) 2026 MuseScore Limited and others
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

import QtQuick

import Muse.Ui

import MuseScore.AppShell

AppWindow {
    id: root

    // The native Android shell handles the system bar insets itself:
    // ScoreActivity pads its overlay by the real WindowInsets and forwards the
    // same values to QML (nativeTopInset/nativeBottomInset/nativeLeftInset/
    // nativeRightInset). Since Qt 6.9 an ApplicationWindow also pads its
    // contentItem by the window's safe area margins, which on Android 15
    // edge-to-edge are the status and navigation bars, so the canvas would be
    // inset twice and leave a status-bar-high blank below the header. Turn
    // that automatic padding off.
    topPadding: 0
    leftPadding: 0
    rightPadding: 0
    bottomPadding: 0

    // The desktop shell (WindowContent) draws a menu-like command bar, a page
    // tab bar and per-page dock toolbars and panels. On a phone that chrome
    // takes more screen than the score, so the touch build uses its own shell:
    // one page fills the window and every page draws its own compact chrome.
    MobileWindowContent {
        id: window

        anchors.fill: parent
    }

    Component.onCompleted: {
        window.init()
    }
}