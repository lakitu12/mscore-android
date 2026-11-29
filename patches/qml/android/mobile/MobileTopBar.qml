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

pragma ComponentBehavior: Bound

import QtQuick
import QtQuick.Layouts

import Muse.Ui
import Muse.UiComponents

import MuseScore.AppShell

// Compact header of the touch editor: back, title, undo / redo, menu.
//
// The desktop header is the dock main toolbar (page tabs plus the notation,
// playback and undo toolbars) and takes several rows on a phone. Everything
// here is a single row of 44dp touch targets.
Rectangle {
    id: root

    property string title: ""

    signal backRequested()

    signal menuRequested()

    implicitHeight: 46

    color: ui.theme.backgroundPrimaryColor

    AndroidCommandBar {
        id: shell
    }

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom

        height: 1

        color: ui.theme.strokeColor
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 4
        anchors.rightMargin: 4

        spacing: 0

        FlatButton {
            Layout.preferredWidth: 42
            Layout.preferredHeight: 42

            icon: IconCode.ARROW_LEFT
            iconFont: ui.theme.toolbarIconsFont
            transparent: true

            onClicked: root.backRequested()
        }

        Text {
            Layout.fillWidth: true
            Layout.leftMargin: 6
            Layout.rightMargin: 6

            text: root.title

            color: ui.theme.fontPrimaryColor
            font: ui.theme.bodyBoldFont
            elide: Text.ElideRight
            verticalAlignment: Text.AlignVCenter
        }

        FlatButton {
            Layout.preferredWidth: 42
            Layout.preferredHeight: 42

            icon: IconCode.UNDO
            iconFont: ui.theme.toolbarIconsFont
            transparent: true

            onClicked: shell.dispatch("command://notation/undo")
        }

        FlatButton {
            Layout.preferredWidth: 42
            Layout.preferredHeight: 42

            icon: IconCode.REDO
            iconFont: ui.theme.toolbarIconsFont
            transparent: true

            onClicked: shell.dispatch("command://notation/redo")
        }

        FlatButton {
            Layout.preferredWidth: 42
            Layout.preferredHeight: 42

            icon: IconCode.MENU_THREE_DOTS
            iconFont: ui.theme.toolbarIconsFont
            transparent: true

            onClicked: root.menuRequested()
        }
    }
}