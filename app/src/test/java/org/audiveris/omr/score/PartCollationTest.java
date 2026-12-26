//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                               P a r t C o l l a t i o n T e s t                                //
//                                                                                                //
//------------------------------------------------------------------------------------------------//
// <editor-fold defaultstate="collapsed" desc="hdr">
//
//  Copyright © Audiveris 2026. All rights reserved.
//
//  This program is free software: you can redistribute it and/or modify it under the terms of the
//  GNU Affero General Public License as published by the Free Software Foundation, either version
//  3 of the License, or (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
//  without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
//  See the GNU Affero General Public License for more details.
//
//  You should have received a copy of the GNU Affero General Public License along with this
//  program.  If not, see <http://www.gnu.org/licenses/>.
//------------------------------------------------------------------------------------------------//
// </editor-fold>
package org.audiveris.omr.score;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Unit tests for {@link PartCollation}.
 * <p>
 * A system is described by a string like "G:II F GF", with for each part the clefs of its staves
 * and perhaps the name of the part.
 */
public class PartCollationTest
{
    /** Report, for each system, the logical ID assigned to each part. */
    private String collate (String... systems)
    {
        final List<List<PartRef>> sequences = new ArrayList<>();

        for (String system : systems) {
            final SystemRef systemRef = new SystemRef();

            for (String token : system.split(" ")) {
                final String[] fields = token.split(":");
                final PartRef partRef = new PartRef(systemRef, new ArrayList<>());

                for (int i = 0; i < fields[0].length(); i++) {
                    partRef.getStaffConfigs().add(new StaffConfig(5, false));
                }

                partRef.setClefs(fields[0].startsWith("-") ? null : fields[0]);
                partRef.setName((fields.length > 1) ? fields[1] : null);
                systemRef.getParts().add(partRef);
            }

            sequences.add(systemRef.getParts());
        }

        final PartCollation collation = new PartCollation(sequences, null);
        final StringBuilder sb = new StringBuilder();

        for (List<PartRef> sequence : sequences) {
            sb.append(sb.isEmpty() ? "" : " | ");

            for (PartRef partRef : sequence) {
                for (PartCollation.Record record : collation.getRecords()) {
                    if (record.partRefs.contains(partRef)) {
                        sb.append(record.logical.getId());
                    }
                }
            }
        }

        return sb.toString();
    }

    @Test
    public void testInstrumentNames ()
    {
        // Real names are never mixed
        assertEquals("123 | 13 | 23", collate("G:Flute G:Oboe GF", "G:Flute GF", "G:Oboe GF"));
        assertEquals("23 | 13", collate("G:Flute GF", "G:Oboe GF"));
    }

    @Test
    public void testMenOnly ()
    {
        assertEquals("123 | 13 | 23", collate("G F GF", "G GF", "F GF"));
    }

    @Test
    public void testNoClefs ()
    {
        // Older projects, without clefs information
        assertEquals("2 | 12 | 12", collate("--", "- --", "- --"));
    }

    @Test
    public void testSharedStaffThenSplit ()
    {
        // Piano, unison, women + men, then women on two staves
        assertEquals("4 | 14 | 134 | 1234", collate("GF", "G GF", "G F GF", "G G F GF"));
    }

    @Test
    public void testSingleClefChange ()
    {
        // A cello may change its clef
        assertEquals("12 | 12", collate("F GF", "C GF"));
    }

    @Test
    public void testVoiceLabels ()
    {
        // Labels depend on the voices which share the staff, and are often misread
        assertEquals("123 | 123 | 123", collate("G:II F:HI GF", "G F GF", "G F:B GF"));
        assertEquals("1234 | 23", collate("G:S G:A F:T F:B", "G:A F:T"));
    }
}
