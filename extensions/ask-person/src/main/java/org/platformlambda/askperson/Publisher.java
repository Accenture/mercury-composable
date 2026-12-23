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

import java.util.Map;

/**
 * Where a message goes. The protocol hands one message, its topic and the headers of its record to a publisher and
 * learns whether the message was accepted; what publishes - Kafka through a route, a recorder in a test - is not
 * its concern.
 */
@FunctionalInterface
public interface Publisher {

    /**
     * @param topic the topic of the record
     * @param headers the headers of the record: the message's type, its spec and its graph
     * @param message the message, a JSON object
     * @return true when the publisher acknowledged the message
     */
    boolean publish(String topic, Map<String, String> headers, Map<String, Object> message);
}
