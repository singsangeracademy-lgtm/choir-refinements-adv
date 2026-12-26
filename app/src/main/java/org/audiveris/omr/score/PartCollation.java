//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                                    P a r t C o l l a t i o n                                   //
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

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.sheet.SheetStub;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Class <code>PartCollation</code> is in charge of collecting and combining parts across
 * systems and pages so that a part always represents the same instrument all along the score.
 * <p>
 * <p>
 * The strategy used to build LogicalPart's out of PartRef's is based on the following assumptions:
 * <ul>
 * <li>For a part of a system to be combined to a part of another system, they must exhibit the
 * same staves physical configuration:
 * <ol>
 * <li>Same count of staves
 * <li>Same count of lines in corresponding staves
 * <li>Same small attribute if any in corresponding staves
 * </ol>
 * <li>Parts cannot be swapped from one system to the other. In other words, we cannot have say
 * partA followed by partB in a system, and partB followed by partA in another system.</li>
 * <li>Systems with the highest number of parts are processed first, since they tell which parts can
 * appear together. In smaller systems, some parts are hidden or share the same staff.</li>
 * <li>A part generally keeps the same clef at the beginning of each system.</li>
 * <li>When available, we use the part names (or abbreviations). Simple voice labels, such as "I",
 * "II" or "S.A.", are not reliable enough to reject a part.</li>
 * </ul>
 *
 * @author Hervé Bitteur
 */
public class PartCollation
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(PartCollation.class);

    public static final List<StaffConfig> PIANO_CONFIG = StaffConfig.decodeCsv(
            constants.pianoStaffConfig.getValue());

    /** Cost of creating a new record. Skipping an existing record is free. */
    private static final double NEW_RECORD_COST = 2.0;

    /** Cost of assigning a part to a record with a different clef. */
    private static final double CLEF_COST = 1.0;

    /** Cost of assigning a part to a record with a different name, when names are not reliable. */
    private static final double NAME_COST = 0.5;

    /** Roman or arabic voice numbers (H being often read for II), or SATB letters. */
    private static final Pattern VOICE_LABEL = Pattern.compile(
            "[IVXH1-8l|]{1,4}\\.?|([SATB][.,/ ]*){1,4}[1-4]?");

    //~ Instance fields ----------------------------------------------------------------------------

    /**
     * The sorted list of logical parts, each with its affiliated physical parts.
     */
    private final List<Record> records = new ArrayList<>();

    /**
     * Are the score LogicalPart's locked?.
     */
    private boolean logicalsLocked;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a new <code>PartCollation</code> object.
     *
     * @param sequences the list of sequences of parts
     * @param logicals  the pre-populated list of LogicalPart's, or null if un-locked
     */
    public PartCollation (List<List<PartRef>> sequences,
                          List<LogicalPart> logicals)
    {
        if (logicals != null) {
            logicalsLocked = true;

            // Allocate the records
            for (LogicalPart logical : logicals) {
                records.add(new Record(logical));
            }
        }

        collate(sequences);
    }

    //~ Methods ------------------------------------------------------------------------------------

    //-------//
    // align //
    //-------//
    /**
     * Align the candidate parts of a system with the available records, top down.
     * <p>
     * The vertical order of parts is always preserved.
     * Among all possible alignments, we choose the one with minimum total cost.
     * In case of equality, the upper record is preferred.
     *
     * @param sequence the candidate parts, those manually assigned being excluded
     * @param manuals  records already used by manual assignment
     */
    private void align (List<PartRef> sequence,
                        Set<Record> manuals)
    {
        final List<Record> available = new ArrayList<>(records);
        available.removeAll(manuals);

        final int nc = sequence.size();
        final int nr = available.size();

        // costs[ic][ir]: minimum cost to process candidates from ic on, with records from ir on
        final double[][] costs = new double[nc + 1][nr + 1];

        for (int ic = nc - 1; ic >= 0; ic--) {
            costs[ic][nr] = costs[ic + 1][nr] + NEW_RECORD_COST;

            for (int ir = nr - 1; ir >= 0; ir--) {
                final double match = matchCost(sequence.get(ic), available.get(ir))
                        + costs[ic + 1][ir + 1];
                final double create = NEW_RECORD_COST + costs[ic + 1][ir];
                costs[ic][ir] = Math.min(match, Math.min(create, costs[ic][ir + 1]));
            }
        }

        int ic = 0;
        int ir = 0;

        while (ic < nc) {
            final PartRef partRef = sequence.get(ic);
            final double best = costs[ic][ir];

            if ((ir < nr) && (matchCost(partRef, available.get(ir)) + costs[ic + 1][ir + 1]
                    <= best)) {
                final Record record = available.get(ir);
                record.include(partRef);

                if (!logicalsLocked && (record.logical.getName() == null)) {
                    record.logical.setName(partRef.getName());
                }

                ic++;
                ir++;
            } else if (NEW_RECORD_COST + costs[ic + 1][ir] <= best) {
                if (!logicalsLocked) {
                    // Insert a brand new record, right before the next available one if any
                    final int index = (ir < nr) ? records.indexOf(available.get(ir))
                            : records.size();
                    records.add(index, createRecord(partRef));
                } else {
                    logger.info("  Cannot map {} to any logical", partRef.toQualifiedString());
                }

                ic++;
            } else {
                ir++;
            }
        }
    }

    //--------------------//
    // areClefsCompatible //
    //--------------------//
    private static boolean areClefsCompatible (String one,
                                               String two)
    {
        if ((one == null) || (two == null) || (one.length() != two.length())) {
            return true; // We can't tell
        }

        for (int i = 0; i < one.length(); i++) {
            final char c1 = one.charAt(i);
            final char c2 = two.charAt(i);

            if ((c1 != '?') && (c2 != '?') && (c1 != c2)) {
                return false;
            }
        }

        return true;
    }

    //---------//
    // collate //
    //---------//
    /**
     * The heart of the part collation algorithm, when we collate parts across several pages.
     * <p>
     * The systems with the highest number of parts are processed first, because they tell which parts
     * can appear together. Smaller systems, where some parts are hidden or share the same
     * staff, are then easier to align.
     *
     * @param sequences a list of sequences of candidate parts (one sequence = one system)
     */
    private void collate (List<List<PartRef>> sequences)
    {
        final List<List<PartRef>> sorted = new ArrayList<>(sequences);
        sorted.sort(Comparator.comparingInt( (List<PartRef> sequence) -> -sequence.size()));

        for (List<PartRef> sequence : sorted) {
            // Respect manual assignments if any
            final Set<Record> manuals = new LinkedHashSet<>();
            final List<PartRef> candidates = new ArrayList<>();

            for (PartRef partRef : sequence) {
                if (partRef.isManual()) {
                    final Record record = getRecord(partRef.getLogicalId());
                    if (record != null) {
                        manuals.add(record);
                        record.partRefs.add(partRef);
                    }
                } else {
                    candidates.add(partRef);
                }
            }

            align(candidates, manuals);
        }

        if (!logicalsLocked) {
            // Assign ids to logical parts
            renumberRecords();
        }
    }

    //--------------//
    // createRecord //
    //--------------//
    /**
     * Build a new Record based on provided PartRef.
     *
     * @param partRef the provided candidate partRef
     * @return the created record
     */
    private Record createRecord (PartRef partRef)
    {
        // Create a brand new logical part for this candidate part
        final LogicalPart logical = new LogicalPart(
                0, // This id indicates a just-created logical
                partRef.getStaffCount(),
                partRef.getStaffConfigs());
        logical.setName(partRef.getName());
        logical.setAbbreviation(null);
        logical.setStaffConfigs(partRef.getStaffConfigs());
        logger.debug("Created {} from {}", logical, partRef);

        final Record record = new Record(logical);
        record.include(partRef);

        return record;
    }

    //-------------//
    // dumpRecords //
    //-------------//
    /**
     * Dump content of collated records.
     */
    public void dumpRecords ()
    {
        StringBuilder sb = new StringBuilder();

        for (Record record : records) {
            sb.append("\n").append(record.logical);

            for (PartRef partRef : record.partRefs) {
                final SystemRef system = partRef.getSystem();
                final int rank = 1 + system.getParts().indexOf(partRef);
                final PageRef page = system.getPage();
                final SheetStub stub = page.getStub();

                sb.append("\n   ") //
                        .append(partRef) //
                        .append(" rank:").append(rank) //
                        .append(" in ").append(stub) //
                        .append(", Page#").append(page.getId()) //
                        .append(", System#").append(system.getId());
            }
        }

        logger.info("PartCollation records:{}", sb);
    }

    //-----------//
    // getRecord //
    //-----------//
    /**
     * Report the Record for the provided logical ID.
     *
     * @param logicalId the provided logical id
     * @return the Record found or null
     */
    private Record getRecord (int logicalId)
    {
        for (Record record : records) {
            if (record.logical.getId() == logicalId) {
                return record;
            }
        }

        logger.warn("Cannot find logical for id {}", logicalId);
        return null;
    }

    //------------//
    // getRecords //
    //------------//
    /**
     * Report the collation records.
     *
     * @return the collation records
     */
    public List<Record> getRecords ()
    {
        return records;
    }

    //--------------//
    // isVoiceLabel //
    //--------------//
    /**
     * Report whether the provided name is a simple voice label, like "I", "III", "S.A." or "B".
     * <p>
     * In choral scores, such labels vary along the score according to the voices that share the
     * staff, and OCR is not reliable on them. So, they cannot be used to reject a part.
     *
     * @param name the name to check
     * @return true if so
     */
    static boolean isVoiceLabel (String name)
    {
        return VOICE_LABEL.matcher(name).matches();
    }

    //-----------//
    // matchCost //
    //-----------//
    /**
     * Report the cost of assigning the candidate part to the provided record.
     *
     * @param partRef the candidate part
     * @param record  the record to check
     * @return the assignment cost, infinite if they are not compatible
     */
    private double matchCost (PartRef partRef,
                              Record record)
    {
        final LogicalPart logical = record.logical;

        // Check parts are compatible in terms of staves counts
        if (logical.getStaffCount() != partRef.getStaffCount()) {
            return Double.POSITIVE_INFINITY;
        }

        // Check parts are compatible in terms of line counts
        // For backward compatibility w/ old OMRs, check is made only if line counts exist
        final List<StaffConfig> staffConfigs = partRef.getStaffConfigs();

        if (!staffConfigs.isEmpty() //
                && !logical.getStaffConfigs().isEmpty() //
                && !Objects.deepEquals(logical.getStaffConfigs(), staffConfigs)) {
            return Double.POSITIVE_INFINITY;
        }

        double cost = 0;

        // Check names
        final String name = partRef.getName();
        final String logicalName = logical.getName();

        if ((name != null) && (logicalName != null) //
                && !name.equalsIgnoreCase(logicalName) //
                && !name.equalsIgnoreCase(logical.getAbbreviation())) {
            if (!isVoiceLabel(name) && !isVoiceLabel(logicalName) //
                    && !Objects.deepEquals(staffConfigs, PIANO_CONFIG)) {
                return Double.POSITIVE_INFINITY;
            }

            cost += NAME_COST;
        }

        // Check clefs
        if (!areClefsCompatible(partRef.getClefs(), record.clefs)) {
            cost += CLEF_COST;
        }

        return cost;
    }

    //-----------------//
    // renumberRecords //
    //-----------------//
    /**
     * Renumber the records.
     */
    private void renumberRecords ()
    {
        for (int i = 0; i < records.size(); i++) {
            final Record record = records.get(i);
            final int id = i + 1;
            record.logical.setId(id);
            logger.debug("Final {}", record.logical);
        }
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.String pianoStaffConfig = new Constant.String(
                "5,5",
                "Typical staff configuration for the piano part");
    }

    //--------//
    // Record //
    //--------//
    /**
     * Records a LogicalPart with its affiliated (physical) PartRef's.
     */
    public static class Record
    {
        /** Recording logical part. */
        final LogicalPart logical;

        /** Affiliated candidate parts. */
        final List<PartRef> partRefs = new ArrayList<>();

        /** Clefs of the first affiliated part with known clefs, if any. */
        String clefs;

        public Record (LogicalPart logical)
        {
            this.logical = logical;
        }

        /**
         * Include the provided part in this record.
         *
         * @param partRef the part to include
         */
        void include (PartRef partRef)
        {
            partRefs.add(partRef);

            if (clefs == null) {
                clefs = partRef.getClefs();
            }
        }

        @Override
        public String toString ()
        {
            return new StringBuilder(getClass().getSimpleName()).append('{') //
                    .append(logical) //
                    .append(" affs:").append(partRefs.size())//
                    .append('}').toString();
        }
    }
}
