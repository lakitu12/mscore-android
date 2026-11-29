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

import Muse.Ui
import Muse.Dock

import MuseScore.AppShell

// Touch layout of the notation page.
//
// Same page uri, same notation view and the same panel components as the
// desktop page, but no dock toolbars, no dock panels and no dock status bar:
// the editor puts everything except the score behind a header, a bottom bar
// and a bottom sheet.
DockPage {
    id: root

    objectName: "Notation"
    uri: "musescore://notation"

    property NotationPageModel pageModel: NotationPageModel {}

    onInited: {
        Qt.callLater(pageModel.init)
    }

    mainToolBars: []
    toolBars: []
    panels: []

    central: MobileNotationEditor {
        pageModel: root.pageModel
    }
}