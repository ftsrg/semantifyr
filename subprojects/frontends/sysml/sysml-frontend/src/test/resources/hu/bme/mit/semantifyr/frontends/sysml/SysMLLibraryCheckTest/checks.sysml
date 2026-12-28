// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Integer;

part def Counter {
    attribute count : Integer := 0;
}

part def WithoutInitial {
    exhibit state behaviour {
        entry; then Busy;
        state Busy {
            state Inner;
            transition first Inner then Inner;
        }
    }
}

part def WithInitial {
    exhibit state behaviour {
        entry; then Busy;
        state Busy {
            entry; then Inner;
            state Inner;
        }
    }
}

part def ClosedInitial {
    exhibit state behaviour {
        entry action setup;
        transition enter first setup if false then Idle;
        state Idle;
    }
}

part def ClosedLater {
    exhibit state behaviour {
        entry; then Idle;
        state Idle;
        transition leave first Idle if false then Idle;
    }
}

part def BoundAssigned {
    attribute limit : Integer default 3;
    exhibit state behaviour {
        entry; then Idle;
        state Idle {
            entry action raise {
                action change assign limit := 4;
            }
        }
    }
}

part def InitialAssigned {
    attribute limit : Integer default := 3;
    exhibit state behaviour {
        entry; then Idle;
        state Idle {
            entry action raise {
                action change assign limit := 4;
            }
        }
    }
}

part def SharedByRegions {
    attribute count : Integer := 0;
    exhibit state behaviour {
        entry; then Both;
        state Both parallel {
            state Left {
                entry assign count := 1;
            }
            state Right {
                entry; then Deep;
                state Deep {
                    entry assign count := 2;
                }
            }
        }
    }
}

part def SharedInRegion {
    attribute count : Integer := 0;
    attribute other : Integer := 0;
    exhibit state behaviour {
        entry; then Both;
        state Both parallel {
            state Left {
                entry assign count := 1;
                exit assign count := 0;
            }
            state Right {
                entry assign other := 2;
            }
        }
    }
}

verification def CompositeWithoutInitial {
    subject system : WithoutInitial;
    objective {
        require constraint { true }
    }
}

verification def CompositeWithInitial {
    subject system : WithInitial;
    objective {
        require constraint { true }
    }
}

verification def InitialGuardClosed {
    subject system : ClosedInitial;
    objective {
        require constraint { true }
    }
}

verification def LaterGuardClosed {
    subject system : ClosedLater;
    objective {
        require constraint { true }
    }
}

verification def AssignmentToBound {
    subject system : BoundAssigned;
    objective {
        require constraint { true }
    }
}

verification def AssignmentToInitial {
    subject system : InitialAssigned;
    objective {
        require constraint { true }
    }
}

verification def RegionsAssignOne {
    subject system : SharedByRegions;
    objective {
        require constraint { true }
    }
}

verification def RegionsAssignTwo {
    subject system : SharedInRegion;
    objective {
        require constraint { true }
    }
}

verification def RequiresTwo {
    subject system : Counter;
    objective {
        verify requirement bounded {
            require constraint { system.count >= 0 }
            require constraint { system.count <= 1 }
        }
    }
}

verification def ObjectiveRequiresTwo {
    subject system : Counter;
    objective checked {
        require constraint { system.count >= 0 }
        require constraint { system.count <= 1 }
    }
}

verification def VerifiesTwo {
    subject system : Counter;
    objective checked {
        verify requirement {
            require constraint { system.count >= 0 }
        }
        verify requirement {
            require constraint { system.count <= 1 }
        }
    }
}

verification def VerifiesAndRequires {
    subject system : Counter;
    objective checked {
        require constraint { system.count >= 0 }
        verify requirement {
            require constraint { system.count <= 1 }
        }
    }
}

verification def WithoutObjective {
    subject system : Counter;
}

verification def RequiresNothing {
    subject system : Counter;
    objective {
        verify requirement empty;
    }
}

verification def VerifiesOne {
    subject system : Counter;
    objective {
        verify requirement {
            require constraint { system.count >= 0 }
        }
    }
}

verification def TemporalBelowAnd {
    subject system : Counter;
    objective {
        require constraint bounded { mustAlways(system.count >= 0) and system.count <= 1 }
    }
}

verification def TemporalInsideTemporal {
    subject system : Counter;
    objective {
        require constraint bounded { not mustAlways(eventually(system.count > 0)) }
    }
}

verification def TemporalBelowNegations {
    subject system : Counter;
    objective {
        require constraint { not (not mustAlways(system.count >= 0)) }
    }
}
