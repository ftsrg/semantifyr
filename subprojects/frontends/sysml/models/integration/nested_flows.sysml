// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

item def Signal;

port def SignalOut { out item signal : Signal; }
port def SignalIn { in item signal : Signal; }

part def Sender {
    port output : SignalOut;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Sent;
        transition first Idle do action { send new Signal() via output; } then Sent;
    }
}

part def Receiver {
    port input : SignalIn;

    exhibit state Behaviour {
        entry; then Waiting;
        state Waiting;
        state Received;
        transition first Waiting accept : Signal via input then Received;
    }
}

part def Station {
    port output : SignalOut;
    part sender : Sender;
    part receiver : Receiver;
    bind output = sender.output;
    flow from sender.output to receiver.input;
}

part def Network {
    part station : Station;
    part receiver : Receiver;
    flow from station.output to receiver.input;
}

verification def FlowInANestedPartDelivers {
    subject system : Network;
    objective {
        require constraint { eventually(isStateActive(system.station.receiver.Behaviour.Received)) }
    }
}

verification def FlowFromANestedPartDelivers {
    subject system : Network;
    objective {
        require constraint { eventually(isStateActive(system.receiver.Behaviour.Received)) }
    }
}

verification def NestedReceiverReactsOnlyAfterItsSender {
    subject system : Network;
    objective {
        require constraint { mustAlways(not isStateActive(system.station.receiver.Behaviour.Received) or isStateActive(system.station.sender.Behaviour.Sent)) }
    }
}
