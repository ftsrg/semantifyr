// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

item def Question;
item def Answer;

port def QuestionPort {
    out item question : Question;
}

port def AnswerPort {
    out item answer : Answer;
}

part def Asker {
    port question : QuestionPort;
    port answer : ~AnswerPort;

    exhibit state Behaviour {
        transition first start then Asking;

        state Asking {
            entry action { send new Question() via question; }
        }
        state Preparing;
        state Listening;
        state Answered;

        transition first Asking then Preparing;
        transition first Preparing then Listening;
        transition first Listening accept : Answer via answer then Answered;
    }
}

part def Answerer {
    port question : ~QuestionPort;
    port answer : AnswerPort;

    exhibit state Behaviour {
        transition first start then Waiting;

        state Waiting;
        state Done;

        transition first Waiting accept : Question via question do action { send new Answer() via answer; } then Done;
    }
}

part def Conversation {
    part asker : Asker;
    part answerer : Answerer;

    interface asker.question to answerer.question;
    interface answerer.answer to asker.answer;
}

verification def QuestionAnswered {
    subject system : Conversation;

    objective {
        verify requirement {
            require constraint {
                eventually(isStateActive(system.answerer.Behaviour.Done))
            }
        }
    }
}

verification def AnswerHeard {
    subject system : Conversation;

    objective {
        verify requirement {
            require constraint {
                eventually(isStateActive(system.asker.Behaviour.Answered))
            }
        }
    }
}
