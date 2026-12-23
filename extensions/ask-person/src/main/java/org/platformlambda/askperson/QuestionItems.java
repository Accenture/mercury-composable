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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a question asks (RFC-0022 sections 9.2 and 9.5): the items a node maps itself, or the items derived from
 * the agent loop's approval block - one for each call that waits. An ask row gives its question as the prompt and
 * is a choice when it carries options and a text when it does not; a marked write is a yes or no whose context
 * holds the call, since a person cannot approve what they cannot see.
 */
final class QuestionItems {
    static final String ID = "id";
    static final String KIND = "kind";
    static final String PROMPT = "prompt";
    static final String OPTIONS = "options";
    static final String CONTEXT = "context";
    static final String VALUE = "value";
    static final String LABEL = "label";
    static final String YES_NO = "yes_no";
    static final String CHOICE = "choice";
    static final String TEXT = "text";
    static final String ASK = "ask";
    private static final String ITEMS = "items";
    private static final String CALLS = "calls";
    private static final String NAME = "name";
    private static final String ROUTE = "route";
    private static final String INPUT = "input";
    private static final String WAIT = "wait";
    private static final String QUESTION = "question";
    private static final Set<String> KINDS = Set.of(YES_NO, CHOICE, TEXT);
    private static final String ITEM = "item '";

    private QuestionItems() { }

    /**
     * The items of a question and, when they came from the loop, the calls behind them.
     *
     * @param items what must be answered, in the standard shape
     * @param waiting the calls that wait, each with its id and whether it is an ask row; empty for a node's own items
     * @param others the calls of the same turn that do not wait, shown with the question
     * @param fromCalls true when the items were derived from the loop's calls
     */
    record Derived(List<Map<String, Object>> items, List<Map<String, Object>> waiting,
                   List<Map<String, Object>> others, boolean fromCalls) { }

    static Derived of(Map<String, Object> input) throws AppException {
        var items = input.get(ITEMS);
        var calls = input.get(CALLS);
        if (items != null && calls != null) {
            throw Fields.bad("give items or calls, not both");
        }
        if (items == null && calls == null) {
            throw Fields.bad("items or calls is required");
        }
        return calls == null ? new Derived(checked(items), List.of(), List.of(), false) : fromCalls(calls);
    }

    private static Derived fromCalls(Object calls) throws AppException {
        if (!(calls instanceof List<?> list) || list.isEmpty()) {
            throw Fields.bad("calls must be a non-empty list of the loop's calls");
        }
        var items = new ArrayList<Map<String, Object>>();
        var waiting = new ArrayList<Map<String, Object>>();
        var others = new ArrayList<Map<String, Object>>();
        for (var entry : list) {
            if (!(entry instanceof Map<?, ?> call) || !Fields.said(call.get(ID)) || !Fields.said(call.get(NAME))) {
                throw Fields.bad("each call needs an id and a name");
            }
            if (!Boolean.TRUE.equals(call.get(WAIT))) {
                others.add(shown(call));
                continue;
            }
            boolean ask = Boolean.TRUE.equals(call.get(ASK));
            items.add(ask ? askRow(call) : markedWrite(call));
            var row = new LinkedHashMap<String, Object>();
            row.put(ID, call.get(ID));
            row.put(ASK, ask);
            waiting.add(row);
        }
        if (items.isEmpty()) {
            throw Fields.bad("no call waits for a person");
        }
        return new Derived(checked(items), waiting, others, true);
    }

    /** A call as a person sees it: its id, its name, and its route and input when it has them. */
    private static Map<String, Object> shown(Map<?, ?> call) {
        var copy = new LinkedHashMap<String, Object>();
        for (var name : List.of(ID, NAME, ROUTE, INPUT)) {
            if (call.get(name) != null) {
                copy.put(name, call.get(name));
            }
        }
        return copy;
    }

    private static Map<String, Object> markedWrite(Map<?, ?> call) {
        var context = shown(call);
        context.remove(ID);
        var item = new LinkedHashMap<String, Object>();
        item.put(ID, call.get(ID));
        item.put(KIND, YES_NO);
        item.put(PROMPT, call.get(NAME));
        item.put(CONTEXT, context);
        return item;
    }

    private static Map<String, Object> askRow(Map<?, ?> call) throws AppException {
        var input = call.get(INPUT) instanceof Map<?, ?> map ? map : Map.of();
        if (!Fields.said(input.get(QUESTION))) {
            throw Fields.bad("the ask row '" + call.get(ID) + "' needs a question");
        }
        var options = input.get(OPTIONS) instanceof List<?> list ? optionsOf(list) : null;
        var item = new LinkedHashMap<String, Object>();
        item.put(ID, call.get(ID));
        item.put(KIND, input.get(KIND) != null ? input.get(KIND) : kindOf(options));
        item.put(PROMPT, input.get(QUESTION));
        if (options != null) {
            item.put(OPTIONS, options);
        }
        return item;
    }

    private static String kindOf(List<Object> options) {
        return options == null ? TEXT : CHOICE;
    }

    /** A model may give an option as text: it is then both the value and the label. */
    private static List<Object> optionsOf(List<?> options) {
        var list = new ArrayList<>();
        for (var option : options) {
            if (option instanceof String text) {
                var pair = new LinkedHashMap<String, Object>();
                pair.put(VALUE, text);
                pair.put(LABEL, text);
                list.add(pair);
            } else {
                list.add(option);
            }
        }
        return list;
    }

    private static List<Map<String, Object>> checked(Object items) throws AppException {
        if (!(items instanceof List<?> list) || list.isEmpty()) {
            throw Fields.bad("items must be a non-empty list");
        }
        var result = new ArrayList<Map<String, Object>>();
        var seen = new HashSet<String>();
        for (var entry : list) {
            if (!(entry instanceof Map<?, ?> item) || !Fields.said(item.get(ID)) || !Fields.said(item.get(PROMPT))
                    || !(item.get(KIND) instanceof String)) {
                throw Fields.bad("each item needs an id, a kind and a prompt");
            }
            var id = (String) item.get(ID);
            if (!seen.add(id)) {
                throw Fields.bad(ITEM + id + "' is given twice");
            }
            result.add(checkedItem(id, item));
        }
        return result;
    }

    private static Map<String, Object> checkedItem(String id, Map<?, ?> item) throws AppException {
        var kind = (String) item.get(KIND);
        if (!KINDS.contains(kind)) {
            throw Fields.bad(ITEM + id + "' has kind '" + kind + "' - a kind is yes_no, choice or text");
        }
        var copy = new LinkedHashMap<String, Object>();
        copy.put(ID, id);
        copy.put(KIND, kind);
        copy.put(PROMPT, item.get(PROMPT));
        if (CHOICE.equals(kind)) {
            copy.put(OPTIONS, checkedOptions(id, item.get(OPTIONS)));
        } else if (item.get(OPTIONS) != null) {
            throw Fields.bad(ITEM + id + "' takes no options - only a choice has them");
        }
        if (item.get(CONTEXT) instanceof Map<?, ?> context) {
            copy.put(CONTEXT, context);
        } else if (item.get(CONTEXT) != null) {
            throw Fields.bad("the context of item '" + id + "' must be an object");
        }
        return copy;
    }

    private static List<Map<String, Object>> checkedOptions(String id, Object options) throws AppException {
        var needs = ITEM + id + "' is a choice and needs options, each with a value and a label";
        if (!(options instanceof List<?> list) || list.isEmpty()) {
            throw Fields.bad(needs);
        }
        var result = new ArrayList<Map<String, Object>>();
        var seen = new HashSet<String>();
        for (var entry : list) {
            if (!(entry instanceof Map<?, ?> option) || !Fields.said(option.get(VALUE))
                    || !Fields.said(option.get(LABEL))) {
                throw Fields.bad(needs);
            }
            var value = (String) option.get(VALUE);
            if (!seen.add(value)) {
                throw Fields.bad("option '" + value + "' of item '" + id + "' is given twice");
            }
            var copy = new LinkedHashMap<String, Object>();
            copy.put(VALUE, value);
            copy.put(LABEL, option.get(LABEL));
            result.add(copy);
        }
        return result;
    }
}
