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
import QtQuick.Controls

import Muse.Ui
import Muse.UiComponents

// Touch replacement for the desktop menu bar: a flat row of the file commands
// a tablet user needs, dispatched straight into the command dispatcher.
//
// The flow layout wraps the buttons on narrow phone screens instead of
// clipping the right-hand ones.
Rectangle {
    id: root

    property string title: qsTrc("appshell", "Score")

    implicitHeight: flow.implicitHeight + 2 * flowMargin

    property int flowMargin: 8

    color: ui.theme.backgroundPrimaryColor

    Flow {
        id: flow

        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top
        anchors.margins: root.flowMargin

        spacing: 8

        FlatButton {
            text: qsTrc("action", "Open")
            onClicked: bar.dispatch("command://project/open")
        }

        FlatButton {
            text: qsTrc("action", "New")
            onClicked: bar.dispatch("command://project/new")
        }

        FlatButton {
            text: qsTrc("action", "Save")
            onClicked: bar.dispatch("command://project/save")
        }

        FlatButton {
            text: qsTrc("action", "Export")
            onClicked: bar.dispatch("command://project/export")
        }

        FlatButton {
            text: qsTrc("action", "Play")
            onClicked: bar.dispatch("command://playback/play-toggle")
        }

        FlatButton {
            id: panelsButton

            // "Panels" has no entry in the translation pool, so the menu is
            // icon only; the tooltip still explains it on hover.
            icon: IconCode.MENU_THREE_DOTS
            toolTipTitle: qsTrc("appshell", "Panels")
            implicitWidth: 44
            onClicked: panelsPopup.open()
        }

        FlatButton {
            text: qsTrc("action", "Preferences")
            onClicked: bar.dispatch("command://app/preferences")
        }

        Popup {
            id: panelsPopup

            parent: panelsButton
            y: panelsButton.height + 4
            width: 200

            padding: 8

            contentItem: Column {
                spacing: 4

                FlatButton {
                    width: 184
                    text: qsTrc("appshell", "Palettes")
                    onClicked: {
                        bar.toggleDockPanel("palettesPanel")
                        panelsPopup.close()
                    }
                }

                FlatButton {
                    width: 184
                    text: qsTrc("appshell", "Layout")
                    onClicked: {
                        bar.toggleDockPanel("layoutPanel")
                        panelsPopup.close()
                    }
                }

                FlatButton {
                    width: 184
                    text: qsTrc("appshell", "Properties")
                    onClicked: {
                        bar.toggleDockPanel("propertiesPanel")
                        panelsPopup.close()
                    }
                }
            }
        }
    }

    AndroidCommandBar {
        id: bar
    }
}
