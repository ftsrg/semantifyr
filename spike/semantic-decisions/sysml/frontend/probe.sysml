private import ScalarValues::Boolean;
private import ScalarValues::Integer;

item def EventE;
item def EventF;

port def PortE { in item e : EventE; }
port def PortEFOut { out item e : EventE; out item f : EventF; }

part def Receiver {
    attribute count : Integer := 0;
    port input : PortE;
    exhibit state Behaviour {
        state Idle;
        state GotE {
            entry action { assign count := count + 1; }
        }
        state GotF;
        transition first start then Idle;
        transition first Idle accept : EventE via input then GotE;
        transition first Idle accept : EventF via input then GotF;
    }
}

part def Sender {
    port output : PortEFOut;
    exhibit state Behaviour {
        state Idle;
        state Sent;
        transition first start then Idle;
        transition first Idle do action { send new EventF() via output; } then Sent;
    }
}

part def Listener {
    port input : ~PortEFOut;
    exhibit state Behaviour {
        state Idle;
        state Heard;
        transition first start then Idle;
        transition first Idle accept : EventF via input then Heard;
    }
}

part def Pair {
    part sender : Sender;
    part listener : Listener;
    flow from sender.output to listener.input;
}

part def SuccessionPair {
    part sender : Sender;
    part listener : Listener;
    succession flow from sender.output to listener.input;
}

verification def CountStaysSmall {
    subject system : Receiver;
    objective {
        verify requirement {
            require constraint { system.count < 2 }
        }
    }
}

verification def CountNeverTwo {
    subject system : Receiver;
    objective {
        verify requirement {
            require constraint { not (system.count == 2) }
        }
    }
}

verification def CountNotAlwaysZero {
    subject system : Receiver;
    objective {
        verify requirement {
            require constraint { not mustAlways(system.count == 0) }
        }
    }
}

verification def ReceiverGetsE {
    subject system : Receiver;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.GotE)) }
        }
    }
}

verification def ReceiverGetsF {
    subject system : Receiver;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.GotF)) }
        }
    }
}

verification def ListenerHears {
    subject system : Pair;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.listener.Behaviour.Heard)) }
        }
    }
}

verification def SuccessionListenerHears {
    subject system : SuccessionPair;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.listener.Behaviour.Heard)) }
        }
    }
}

verification def ConjugatedListenerHearsTheEnvironment {
    subject system : Listener;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Heard)) }
        }
    }
}
