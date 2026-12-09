/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import static net.imglib2.blocks.Ranges.Direction.CONSTANT;
import static net.imglib2.blocks.RangesImpl.findRanges_constant;

import java.util.List;

import net.imglib2.Dirty;
import net.imglib2.RandomAccess;
import net.imglib2.img.basictypeaccess.array.ArrayDataAccess;
import net.imglib2.img.cell.AbstractCellImg;
import net.imglib2.img.cell.Cell;
import net.imglib2.img.cell.CellGrid;

/**
 * Does the actual copying work from a primitive array into an {@code
 * AbstractCellImg}.
 * <p>
 * Ranges are found with {@link RangesImpl#FIND_RANGES_CONSTANT}. Without an
 * extension, in-bounds ranges are always {@link Ranges.Direction#FORWARD
 * FORWARD}, and out-of-bounds ranges are {@link Ranges.Direction#CONSTANT
 * CONSTANT}, which are skipped. That is, the block is clipped to the image.
 *
 * @param <S>
 * 		source type, the primitive array type corresponding to {@code T}
 * 		({@code T} itself, if {@code T} is an array type)
 * @param <T>
 * 		target type, a primitive array or buffer type
 * 		(e.g., {@code int[]} or {@code IntBuffer})
 */
class CellImgRangeWriter< S, T > implements RangeWriter< S >
{
	private final int n;
	private final CellGrid cellGrid;
	private final RandomAccess< ? extends Cell< ? > > cellAccess;
	private final long[] imgDims;
	private final MemCopy< S, T > memCopy;

	private final List< Ranges.Range >[] rangesPerDimension;
	private final Ranges.Range[] ranges;

	// steps and offsets in the (src) block
	private final int[] bsteps;
	private final int[] boffsets;

	// dimensions and steps in the (dest) cell
	private final int[] cdims;
	private final int[] csteps;

	private final int[] lengths;

	public CellImgRangeWriter(
			final AbstractCellImg< ?, ?, ?, ? > cellImg,
			final MemCopy< S, T > memCopy )
	{
		n = cellImg.numDimensions();
		cellGrid = cellImg.getCellGrid();
		cellAccess = cellImg.getCells().randomAccess();
		imgDims = cellImg.dimensionsAsLongArray();

		this.memCopy = memCopy;

		rangesPerDimension = new List[ n ];
		ranges = new Ranges.Range[ n ];

		bsteps = new int[ n ];
		boffsets = new int[ n + 1 ];
		cdims = new int[ n ];
		csteps = new int[ n ];
		lengths = new int[ n ];
	}

	// creates an independent copy of {@code other}
	private CellImgRangeWriter( final CellImgRangeWriter< S, T > writer )
	{
		n = writer.n;
		cellGrid = writer.cellGrid;
		cellAccess = writer.cellAccess.copy();
		imgDims = writer.imgDims.clone();
		memCopy = writer.memCopy;

		rangesPerDimension = new List[ n ];
		ranges = new Ranges.Range[ n ];
		bsteps = new int[ n ];
		boffsets = new int[ n + 1 ];
		cdims = new int[ n ];
		csteps = new int[ n ];
		lengths = new int[ n ];
	}

	@Override
	public CellImgRangeWriter< S, T > newInstance()
	{
		return new CellImgRangeWriter<>( this );
	}

	/**
	 * Write the {@code src} array, interpreted as a block of the given
	 * {@code size}, into the dest image, starting at {@code destPos}.
	 * <p>
	 * This finds the dest range lists for all dimensions and then calls
	 * {@link #write(Object, int)} to iterate all range combinations.
	 *
	 * @param destPos
	 * 		min coordinates of the block in the dest Img.
	 * @param src
	 * 		source array. Type is {@code byte[]}, {@code float[]},
	 * 		etc, corresponding to the dest Img's native type.
	 * @param size
	 * 		dimensions of the block.
	 */
	@Override
	public void write( final long[] destPos, final S src, final int[] size )
	{
		// find ranges
		for ( int d = 0; d < n; ++d )
			rangesPerDimension[ d ] = findRanges_constant( destPos[ d ], size[ d ], imgDims[ d ], cellGrid.cellDimension( d ) );

		// copy data
		setupBlockSize( size );
		write( src, n - 1 );
	}

	/**
	 * Iterate the {@code rangesPerDimension} list for the given dimension
	 * {@code d} and recursively call itself for iterating dimension {@code d-1}.
	 * {@code CONSTANT} (out-of-bounds) ranges are skipped.
	 *
	 * @param src
	 * 		source array. Type is {@code byte[]}, {@code float[]},
	 * 		etc, corresponding to the dest Img's native type.
	 * @param d
	 * 		current dimension. This method calls itself recursively with
	 * 		        {@code d-1} until {@code d==0} is reached.
	 */
	private void write( final S src, final int d )
	{
		for ( final Ranges.Range range : rangesPerDimension[ d ] )
		{
			if ( range.dir == CONSTANT )
				continue;
			ranges[ d ] = range;
			updateRange( d );
			if ( d > 0 )
				write( src, d - 1 );
			else
				writeRanges( src );
		}
	}

	private void setupBlockSize( final int[] size )
	{
		bsteps[ 0 ] = 1;
		for ( int d = 0; d < n - 1; ++d )
			bsteps[ d + 1 ] = bsteps[ d ] * size[ d ];
	}

	private void updateRange( final int d )
	{
		final Ranges.Range r = ranges[ d ];
		cellAccess.setPosition( r.gridx, d );
		lengths[ d ] = r.w;
		boffsets[ d ] = boffsets[ d + 1 ] + bsteps[ d ] * r.x; // boffsets[ n ] == 0
		cdims[ d ] = cellGrid.getCellDimension( d, r.gridx );
	}

	/**
	 * Once we get here, {@link #setupBlockSize} and {@link #updateRange} for
	 * all dimensions have been called, so the {@code bsteps}, {@code
	 * boffsets}, {@code cdims}, and {@code lengths} fields have been
	 * appropriately set up for the current Range combination. Also {@code
	 * cellAccess} is positioned on the corresponding cell. All ranges are
	 * {@code FORWARD}.
	 * <p>
	 * This computes the cell steps {@code csteps} and the cell offset of the
	 * current Range combination, merges adjacent dimensions into one longer
	 * run where both the block and the cell are contiguous, and then copies
	 * line by line (via {@link #writeRangesRecursively}). Finally, the cell's
	 * access is marked {@link net.imglib2.Dirty dirty} (if it tracks that):
	 * writing directly into the storage array bypasses the access's own
	 * {@code setValue}, which would otherwise do it.
	 */
	private void writeRanges( final S src )
	{
		csteps[ 0 ] = 1;
		for ( int d = 0; d < n - 1; ++d )
			csteps[ d + 1 ] = csteps[ d ] * cdims[ d ];

		int cOffset = 0;
		for ( int d = 0; d < n; ++d )
			cOffset += csteps[ d ] * ranges[ d ].cellx;

		// try to merge adjacent runs
		for ( int d = 1; d < n; ++d )
		{
			if ( csteps[ d ] != bsteps[ d ] || bsteps[ d ] != lengths[ 0 ] )
				break;
			lengths[ 0 ] *= lengths[ d ];
			lengths[ d ] = 1;
		}

		final int bOffset = boffsets[ 0 ];

		final ArrayDataAccess< ? > access = ( ArrayDataAccess< ? > ) cellAccess.get().getData();
		final T dest = ( T ) access.getCurrentStorageArray();
		if ( n > 1 )
			writeRangesRecursively( src, bOffset, dest, cOffset, n - 1 );
		else
			memCopy.copyForward( src, bOffset, dest, cOffset, lengths[ 0 ] );

		if ( access instanceof Dirty )
			( ( Dirty ) access ).setDirty();
	}

	/**
	 * Recursively copy the current Range combination, iterating dimension
	 * {@code d} and calling itself for dimension {@code d-1}. At {@code d==1},
	 * all lines of dimension 0 are copied with a single {@link
	 * MemCopy#copyLines} call.
	 *
	 * @param src
	 * 		source array (the block)
	 * @param srcPos
	 * 		index in {@code src} where the current (d+1)-dimensional box starts
	 * @param dest
	 * 		dest array (the cell storage)
	 * @param destPos
	 * 		index in {@code dest} where the current (d+1)-dimensional box starts
	 * @param d
	 * 		current dimension
	 */
	private void writeRangesRecursively( final S src, final int srcPos, final T dest, final int destPos, final int d )
	{
		final int length = lengths[ d ];
		final int bstep = bsteps[ d ];
		final int cstep = csteps[ d ];
		if ( d > 1 )
			for ( int i = 0; i < length; ++i )
				writeRangesRecursively( src, srcPos + i * bstep, dest, destPos + i * cstep, d - 1 );
		else
			memCopy.copyLines( 1, lengths[ 0 ], length, src, srcPos, bstep, dest, destPos, cstep );
	}
}
