// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Boolean;

item def Signal;

port def SignalPort {
    out item signal : Signal;
}

part def Sender {
    port output : SignalPort;

    exhibit state Behaviour {
        transition first start then Sent;

        state Sent {
            entry action { send new Signal() via output; }
        }
    }
}

part def Receiver {
    attribute ready : Boolean := false;
    attribute paused : Boolean := false;
    port input : ~SignalPort;

    exhibit state Behaviour {
        transition first start then Waiting;

        state Waiting {
            transition first start then Preparing;

            state Preparing;
            state Prepared;

            transition first Preparing do action { assign ready := true; } then Prepared;
        }
        state Paused;
        state Accepted;

        transition first Waiting accept : Signal via input if ready then Accepted;
        transition first Waiting if ready do action { assign paused := true; } then Paused;
        transition first Paused then Waiting;
    }
}

part def Link {
    part sender : Sender;
    part receiver : Receiver;

    interface sender.output to receiver.input;
}

verification def ReceiverReady {
    subject system : Link;

    objective {
        verify requirement {
            require constraint {
                eventually(system.receiver.ready)
            }
        }
    }
}

verification def SignalAcceptedOnceReady {
    subject system : Link;

    objective {
        verify requirement {
            require constraint {
                eventually(isStateActive(system.receiver.Behaviour.Accepted))
            }
        }
    }
}

verification def SignalAcceptedAfterPause {
    subject system : Link;

    objective {
        verify requirement {
            require constraint {
                eventually(isStateActive(system.receiver.Behaviour.Accepted) and system.receiver.paused)
            }
        }
    }
}
