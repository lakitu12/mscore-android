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
import MuseScore.Project

// Touch home page: the recent scores grid with a compact header.
//
// The desktop home page keeps a 260dp side menu (Scores, Plugins, MuseSounds,
// Learn, Account) docked to the left. On a phone that menu eats most of the
// width, so the touch build shows the scores directly and keeps the rest one
// tap away in the header menu.
Item {
    id: root

    Rectangle {
        id: header

        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right

        height: 46

        color: ui.theme.backgroundPrimaryColor

        Rectangle {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.bottom: parent.bottom

            height: 1

            color: ui.theme.strokeColor
        }

        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 16
            anchors.rightMargin: 4

            spacing: 0

            Text {
                Layout.fillWidth: true

                text: qsTrc("appshell", "MuseScore Studio")

                color: ui.theme.fontPrimaryColor
                font: ui.theme.bodyBoldFont
            }

            FlatButton {
                Layout.preferredWidth: 42
                Layout.preferredHeight: 42

                icon: IconCode.SETTINGS_COG
                iconFont: ui.theme.toolbarIconsFont
                transparent: true

                toolTipTitle: qsTrc("action", "Preferences")

                onClicked: shell.dispatch("command://app/preferences")
            }
        }
    }

    ScoresPage {
        id: scoresPage

        //! NOTE A landscape phone leaves about 330dp below the header, less
        //! than the desktop spacing (title row, tab row, 24dp gaps, action row)
        //! needs, so the scores themselves get squeezed out of the page.
        compactHeader: height > 0 && height < 420

        anchors.top: header.bottom
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
    }

    AndroidCommandBar {
        id: shell
    }
}