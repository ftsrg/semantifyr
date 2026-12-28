// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Boolean;
private import ScalarValues::Integer;
private import SI::*;

item def Signal;

port def Feed {
    in item signal : Signal;
}

part def ShortSources {
    port input : Feed;
    attribute isOn : Boolean;
    exhibit state behaviour {
        entry;
        if isOn then On;
        if not isOn then Off;
        state Off;
        accept Signal via input then On;
        accept after 2 [s] then On;
        state On {
            entry; then Bright;
            state Bright;
            then Dim;
            state Dim;
        }
        accept Signal via input then Off;
        exit action leave;
        if isOn then done;
    }
}

part def NamedSources {
    port input : Feed;
    attribute isOn : Boolean;
    exhibit state behaviour {
        entry action init;
        transition first init if isOn then On;
        transition first start if not isOn then Off;
        transition first Off accept Signal via input then On;
        transition first Off accept after 2 [s] then On;
        transition first On accept Signal via input then Off;
        transition first On if isOn then done;
        state Off;
        state On {
            transition first start then Bright;
            transition first Bright then Dim;
            state Bright;
            state Dim;
        }
        exit action leave;
    }
}

part def Counter {
    attribute count : Integer := 0;
    state idle {
        entry assign count := 1;
    }
    state counting {
        entry assign count := 2; then Low;
        state Low;
        then High;
        state High;
    }
}

part def NamesItsState {
    attribute count : Integer := 0;
    state idle {
        entry assign count := 1;
    }
    state counting {
        entry assign count := 2; then Low;
        state Low;
        then High;
        state High;
    }
    exhibit counting;
}

part def NamesAnInheritedState :> Counter {
    exhibit counting;
}

part def DeclaresItsState {
    attribute count : Integer := 0;
    state idle {
        entry assign count := 1;
    }
    exhibit state counting {
        entry assign count := 2; then Low;
        state Low;
        then High;
        state High;
    }
}

requirement counted {
    subject counter : Counter;
    require constraint { eventually(counter.count == 2) }
}

verification def SourcesShort {
    subject system : ShortSources;
    objective {
        require constraint { eventually(isStateActive(system.behaviour.On.Dim)) }
    }
}

verification def SourcesNamed {
    subject system : NamedSources;
    objective {
        require constraint { eventually(isStateActive(system.behaviour.On.Dim)) }
    }
}

verification def ExhibitNamesItsState {
    subject system : NamesItsState;
    objective {
        require constraint { eventually(isStateActive(system.counting.High)) }
    }
}

verification def ExhibitNamesAnInheritedState {
    subject system : NamesAnInheritedState;
    objective {
        require constraint { eventually(isStateActive(system.counting.High)) }
    }
}

verification def ExhibitDeclaresItsState {
    subject system : DeclaresItsState;
    objective {
        require constraint { eventually(isStateActive(system.counting.High)) }
    }
}

verification def SubjectOfTheRequirement {
    subject system : NamesAnInheritedState;
    objective {
        verify counted;
    }
}

verification def SubjectOfTheObjective {
    subject system : NamesAnInheritedState;
    objective {
        subject checked : Counter;
        verify requirement {
            require constraint { eventually(checked.count == 2) }
        }
    }
}

verification def SubjectOfTheCase {
    subject system : NamesAnInheritedState;
    objective {
        verify requirement {
            require constraint { eventually(system.count == 2) }
        }
    }
}
