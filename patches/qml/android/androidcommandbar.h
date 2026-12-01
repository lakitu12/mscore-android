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
#pragma once

#include <qqmlintegration.h>

#include <QObject>
#include <QString>

#include "modularity/ioc.h"
#include "interactive/iinteractive.h"
#include "rcommand/icommanddispatcher.h"

namespace mu::appshell {
// Command entry point for the touch shell.
//
// The desktop menu bar builds its model from the whole command registry and
// pulls in resources that the tablet build does not ship; it crashed on
// startup. This object exposes the handful of commands the shell needs as
// plain strings, so the QML side can stay a simple button row.
class AndroidCommandBar : public QObject, public muse::Contextable
{
    Q_OBJECT

    QML_ELEMENT

    muse::ContextInject<muse::rcommand::ICommandDispatcher> commandDispatcher = { this };
    muse::ContextInject<muse::IInteractive> interactive = { this };

public:
    explicit AndroidCommandBar(QObject* parent = nullptr);

    Q_INVOKABLE void dispatch(const QString& commandCode);

    //! NOTE Page navigation is normally done by the dock main toolbar (the page tabs).
    //! The touch shell has no tab bar, so it asks the interactive service to open a page.
    Q_INVOKABLE void openUri(const QString& uri);

    //! NOTE QML console.log goes to stdout, which Android drops. The touch shell
    //! logs through here so a click can be followed in logcat (tag MSMENU).
    Q_INVOKABLE void trace(const QString& text);
};
}
