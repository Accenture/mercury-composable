/*

    Copyright 2018-2026 Accenture Technology

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package org.platformlambda.askperson;

import org.platformlambda.core.exception.AppException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A reply's answers against the items of its question (RFC-0022 section 6): every item is answered exactly once,
 * with a value that fits its kind - true or false for a yes or no, the value of an option for a choice, text for a
 * text - and an optional note.
 */
final class AnswerCheck {
    static final String NOTE = "note";
    private static final String ITEM = "item '";

    private AnswerCheck() { }

    /**
     * @param items the question's items
     * @param answers the reply's answers
     * @return the answers in the order of the items, each with its id, its value and its note when it has one
     * @throws AppException 400 naming the first rule that an answer breaks
     */
    static List<Map<String, Object>> of(List<Map<String, Object>> items, Object answers) throws AppException {
        if (!(answers instanceof List<?> list) || list.isEmpty()) {
            throw Fields.bad("answers must be a list with one entry for each item");
        }
        var byId = byId(items, list);
        var result = new ArrayList<Map<String, Object>>();
        for (var item : items) {
            var id = String.valueOf(item.get(QuestionItems.ID));
            var answer = byId.get(id);
            if (answer == null) {
                throw Fields.bad(ITEM + id + "' is not answered");
            }
            var value = answer.get(QuestionItems.VALUE);
            checkValue(id, item, value);
            var copy = new LinkedHashMap<String, Object>();
            copy.put(QuestionItems.ID, id);
            copy.put(QuestionItems.VALUE, value);
            if (answer.get(NOTE) instanceof String note) {
                copy.put(NOTE, note);
            } else if (answer.get(NOTE) != null) {
                throw Fields.bad("the note of item '" + id + "' must be text");
            }
            result.add(copy);
        }
        return result;
    }

    private static Map<String, Map<?, ?>> byId(List<Map<String, Object>> items, List<?> answers)
            throws AppException {
        var known = new ArrayList<String>();
        items.forEach(item -> known.add(String.valueOf(item.get(QuestionItems.ID))));
        var byId = new LinkedHashMap<String, Map<?, ?>>();
        for (var entry : answers) {
            if (!(entry instanceof Map<?, ?> answer) || !Fields.said(answer.get(QuestionItems.ID))) {
                throw Fields.bad("each answer needs the id of its item");
            }
            var id = (String) answer.get(QuestionItems.ID);
            if (!known.contains(id)) {
                throw Fields.bad("'" + id + "' is not an item of the question");
            }
            if (byId.put(id, answer) != null) {
                throw Fields.bad(ITEM + id + "' is answered twice");
            }
        }
        return byId;
    }

    private static void checkValue(String id, Map<String, Object> item, Object value) throws AppException {
        switch (String.valueOf(item.get(QuestionItems.KIND))) {
            case QuestionItems.YES_NO -> {
                if (!(value instanceof Boolean)) {
                    throw Fields.bad(ITEM + id + "' takes true or false");
                }
            }
            case QuestionItems.CHOICE -> {
                if (!isOption(item.get(QuestionItems.OPTIONS), value)) {
                    throw Fields.bad(ITEM + id + "' takes the value of one of its options");
                }
            }
            default -> {
                if (!(value instanceof String)) {
                    throw Fields.bad(ITEM + id + "' takes text");
                }
            }
        }
    }

    private static boolean isOption(Object options, Object value) {
        if (options instanceof List<?> list && value instanceof String) {
            for (var option : list) {
                if (option instanceof Map<?, ?> map && value.equals(map.get(QuestionItems.VALUE))) {
                    return true;
                }
            }
        }
        return false;
    }
}
